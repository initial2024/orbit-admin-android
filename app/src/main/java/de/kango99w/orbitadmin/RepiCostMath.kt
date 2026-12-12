package de.kango99w.orbitadmin

internal data class RepiCostEstimate(val breakEven:Double,val gross:Double,val entryFee:Double,val exitFee:Double,val otherCost:Double,val net:Double)
internal data class RepiRiskEstimate(val stop:RepiCostEstimate,val target:RepiCostEstimate,val rewardRisk:Double?)

internal object RepiCostMath {
    // Fixed base quantity, quote-currency equivalent costs, linear payoff only.
    // All prices are assumed executable fills. No leverage or margin assumptions.
    fun estimate(short:Boolean,entry:Double,exit:Double,quantity:Double,entryFeePct:Double,exitFeePct:Double,otherCost:Double):RepiCostEstimate? {
        if(listOf(entry,exit,quantity).any{!it.isFinite()||it !in 1e-9..1e9} ||
            listOf(entryFeePct,exitFeePct).any{!it.isFinite()||it !in 0.0..10.0} ||
            !otherCost.isFinite()||kotlin.math.abs(otherCost)>1e18)return null
        val a=entryFeePct/100;val b=exitFeePct/100
        val sign=if(short)-1.0 else 1.0
        val gross=sign*quantity*(exit-entry)
        val ef=quantity*entry*a
        val xf=quantity*exit*b
        val be=(sign*entry+entry*a+otherCost/quantity)/(sign-b)
        val net=gross-ef-xf-otherCost
        if(!be.isFinite()||be<=0||!net.isFinite())return null
        return RepiCostEstimate(be,gross,ef,xf,otherCost,net)
    }

    fun risk(short:Boolean,entry:Double,stop:Double,target:Double,quantity:Double,entryFeePct:Double,exitFeePct:Double,stopOtherCost:Double,targetOtherCost:Double):RepiRiskEstimate? {
        if(if(short)stop<=entry||target>=entry else stop>=entry||target<=entry)return null
        val s=estimate(short,entry,stop,quantity,entryFeePct,exitFeePct,stopOtherCost)?:return null
        val t=estimate(short,entry,target,quantity,entryFeePct,exitFeePct,targetOtherCost)?:return null
        val rr=if(s.net<0&&t.net>0)(t.net/(-s.net)).takeIf{it.isFinite()}else null
        return RepiRiskEstimate(s,t,rr)
    }
}
