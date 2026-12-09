package de.kango99w.orbitadmin

import java.time.Instant
import kotlin.math.max

/** Deterministic historical cash-only simulation. No exchange or account interface. */
internal object RepiPaperEngine {
    data class Config(val initial:Double=10.0,val fast:Int=7,val slow:Int=14,
        val feePct:Double,val slippagePct:Double,val minimumNotional:Double,
        val drawdownLimitPct:Double=20.0)
    data class Fill(val barEnd:Instant,val side:String,val price:Double,val quantity:Double,val fee:Double,val cashAfter:Double,val reason:String)
    data class Point(val barEnd:Instant,val equity:Double,val baseline:Double)
    data class Result(val initial:Double,val cash:Double,val quantity:Double,val mark:Double,
        val maxDrawdownPct:Double,val halted:Boolean,val fills:List<Fill>,val curve:List<Point>,
        val fees:Double,val minimumBlocked:Int)
    private fun ema(values:List<Double>,n:Int):List<Double?>{
        val out=MutableList<Double?>(values.size){null}
        var value=values.take(n).average()
        out[n-1]=value
        for(i in n until values.size){value+=(values[i]-value)*2/(n+1);out[i]=value}
        return out
    }
    fun run(bars:List<RepiCandle>,cfg:Config):Result{
        require(cfg.initial.isFinite()&&cfg.initial in 0.01..1e6)
        require(cfg.fast in 2..200&&cfg.slow in 3..250&&cfg.fast<cfg.slow)
        require(bars.size in (cfg.slow+5)..10000&&RepiReplayMath.period(bars)!=null)
        require(cfg.feePct.isFinite()&&cfg.feePct in 0.0..10.0&&cfg.slippagePct.isFinite()&&cfg.slippagePct in 0.0..10.0)
        require(cfg.minimumNotional.isFinite()&&cfg.minimumNotional in 0.0..1e6)
        require(cfg.drawdownLimitPct.isFinite()&&cfg.drawdownLimitPct in 1.0..100.0)
        require(bars.all{b->listOf(b.open,b.high,b.low,b.close).all{it.isFinite()&&it in 1e-8..1e9}&&
            b.high>=maxOf(b.open,b.close)&&b.low<=minOf(b.open,b.close)})
        val fee=cfg.feePct/100;val slip=cfg.slippagePct/100
        val closes=bars.map{it.close}
        val fast=ema(closes,cfg.fast);val slow=ema(closes,cfg.slow)
        val first=cfg.slow+1
        var cash=cfg.initial;var quantity=0.0;var peak=cfg.initial;var dd=0.0;var fees=0.0
        var halted=false;var minimumBlocked=0
        val fills=mutableListOf<Fill>();val curve=mutableListOf<Point>()
        fun sellNet(p:Double)=p*(1-slip)*(1-fee)
        val baselineQty=cfg.initial/(bars[first].open*(1+slip)*(1+fee))
        val baselineAllowed=baselineQty*bars[first].open*(1+slip)>=cfg.minimumNotional
        fun sell(b:RepiCandle,raw:Double,reason:String){
            val price=raw*(1-slip)
            val notional=quantity*price
            if(notional<cfg.minimumNotional){minimumBlocked++;return}
            val commission=notional*fee
            cash+=notional-commission;fees+=commission
            fills.add(Fill(b.end,"SELL",price,quantity,commission,cash,reason))
            quantity=0.0
        }
        for(i in first until bars.size){
            val b=bars[i]
            // Only i-2 close can trigger i open. A full intervening bar prevents lookahead.
            val bullish=fast[i-2]!!>slow[i-2]!!
            val bearish=fast[i-2]!!<slow[i-2]!!
            if(quantity>0&&(halted||bearish))sell(b,b.open,if(halted)"DRAWDOWN_HALT" else "EMA_STATE_EXIT")
            else if(quantity==0.0&&!halted&&bullish&&i<bars.lastIndex){
                val price=b.open*(1+slip)
                val notional=cash/(1+fee)
                if(notional<cfg.minimumNotional){minimumBlocked++}
                else if(notional>0){
                    val commission=notional*fee
                    quantity=notional/price
                    cash=0.0;fees+=commission
                    fills.add(Fill(b.end,"BUY",price,quantity,commission,cash,"EMA_STATE_ENTRY"))
                }
            }
            // No fabricated fills at the final close: residual asset is marked, not force-sold.
            val equity=cash+quantity*sellNet(b.close)
            peak=max(peak,equity)
            dd=max(dd,(peak-equity)/peak*100)
            if(dd>=cfg.drawdownLimitPct)halted=true
            val baseline=if(baselineAllowed)baselineQty*sellNet(b.close) else cfg.initial
            curve.add(Point(b.end,equity,baseline))
        }
        return Result(cfg.initial,cash,quantity,curve.last().equity,dd,halted,fills,curve,fees,minimumBlocked)
    }
}
