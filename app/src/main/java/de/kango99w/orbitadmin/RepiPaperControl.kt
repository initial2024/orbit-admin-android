package de.kango99w.orbitadmin

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant

/** Local, session-scoped strategy governance. No downloaded code, training service or trade interface. */
internal data class RepiPaperRevision(val id:Int,val parent:Int?,val fast:Int,val reason:String,val created:String=Instant.now().toString())
internal data class RepiPaperReview(val base:Int,val dataId:String,val mode:String,val candidate:Int?,
    val trainDelta:Double?,val validationDelta:Double?,val validationDrawdownDelta:Double?,
    val eligible:Boolean,val reason:String)
internal data class RepiPaperControl(
    val revisions:List<RepiPaperRevision> = listOf(RepiPaperRevision(1,null,7,"INITIAL")),
    val reviews:List<RepiPaperReview> = emptyList()
){
    val active get()=revisions.last()
    fun review(run:RepiPaperRun):RepiPaperControl{
        require(reviews.size<12&&reviews.none{it.dataId==run.dataId})
        require(run.revision==active.id&&run.config.fast==active.fast&&run.config.slow==14)
        val cut=run.bars.size*3/5
        require(run.bars.size>=60&&cut>=19&&run.bars.size-cut>=19)
        val train=run.bars.take(cut);val validation=run.bars.drop(cut)
        val baseTrain=RepiPaperEngine.run(train,run.config)
        val selected=listOf(5,7,9).filter{it!=active.fast}.map{fast->
            fast to RepiPaperEngine.run(train,run.config.copy(fast=fast))
        }.filter{(_,r)->r.mark>baseTrain.mark+1e-8&&r.maxDrawdownPct<=baseTrain.maxDrawdownPct+1e-8&&!r.halted&&r.fills.isNotEmpty()}
            .maxByOrNull{it.second.mark}
        val assessment=if(selected==null)RepiPaperReview(active.id,run.dataId,run.mode,null,null,null,null,false,"训练段无合格改进")
        else {
            // Candidate chosen on train only. Exactly one candidate is checked on the held-back segment.
            val base=RepiPaperEngine.run(validation,run.config)
            val trial=RepiPaperEngine.run(validation,run.config.copy(fast=selected.first))
            val delta=trial.mark-base.mark
            val dd=trial.maxDrawdownPct-base.maxDrawdownPct
            val ok=delta>1e-8&&dd<=1e-8&&!trial.halted&&trial.fills.isNotEmpty()
            RepiPaperReview(active.id,run.dataId,run.mode,selected.first,selected.second.mark-baseTrain.mark,
                delta,dd,ok,if(ok)"通过本次留出段门禁，仅允许模拟候选" else "留出段收益、回撤或成交门禁未通过")
        }
        return copy(reviews=reviews+assessment)
    }
    fun promote():RepiPaperControl{
        val r=reviews.lastOrNull()?:throw IllegalArgumentException("NO_REVIEW")
        require(r.base==active.id&&r.eligible&&r.candidate in listOf(5,7,9)&&revisions.size<12)
        return copy(revisions=revisions+RepiPaperRevision(active.id+1,active.id,requireNotNull(r.candidate),"REVIEW:"+r.dataId))
    }
    fun rollback(id:Int):RepiPaperControl{
        require(id!=active.id&&revisions.size<12)
        val target=revisions.single{it.id==id}
        return copy(revisions=revisions+RepiPaperRevision(active.id+1,active.id,target.fast,"ROLLBACK_TO:"+target.id))
    }
    fun restore(checkpoint:RepiPaperCheckpoint):RepiPaperControl{
        require(revisions.size<12&&checkpoint.fast in listOf(5,7,9)&&checkpoint.id in 1..12)
        return copy(revisions=revisions+RepiPaperRevision(active.id+1,active.id,checkpoint.fast,"IMPORT_CONFIG_ONLY:R"+checkpoint.id))
    }
    fun checkpointBundle():String=JSONObject().put("schema","repi.paper.checkpoint.v1").put("execution","DISABLED").put("governance",json()).toString()
    fun json():JSONObject=JSONObject().apply{
        put("active_revision",active.id);put("scope","SESSION_PAPER_ONLY")
        put("revisions",JSONArray().apply{revisions.forEach{r->put(JSONObject().apply{
            put("id",r.id);put("parent",r.parent?:JSONObject.NULL);put("fast",r.fast);put("slow",14);put("reason",r.reason);put("created",r.created)
        })}})
        put("reviews",JSONArray().apply{reviews.forEach{r->put(JSONObject().apply{
            put("base",r.base);put("dataset_sha256",r.dataId);put("mode",r.mode);put("candidate_fast",r.candidate?:JSONObject.NULL)
            put("train_delta",r.trainDelta?:JSONObject.NULL);put("validation_delta",r.validationDelta?:JSONObject.NULL)
            put("validation_drawdown_delta",r.validationDrawdownDelta?:JSONObject.NULL);put("eligible",r.eligible);put("reason",r.reason)
        })}})
    }
}
internal data class RepiPaperCheckpoint(val id:Int,val fast:Int,val wasActive:Boolean)
internal object RepiPaperCheckpointParser {
    fun parse(text:String):List<RepiPaperCheckpoint>{
        require(text.toByteArray(Charsets.UTF_8).size<=768*1024)
        val root=JSONObject(text)
        require(root.optString("schema") in listOf("repi.paper.audit.v1","repi.paper.checkpoint.v1"))
        require(root.optString("execution")=="DISABLED")
        val g=root.getJSONObject("governance")
        require(g.optString("scope")=="SESSION_PAPER_ONLY")
        val revisions=g.getJSONArray("revisions")
        require(revisions.length() in 1..12)
        val active=g.getInt("active_revision")
        require(active==revisions.length())
        return (0 until revisions.length()).map{i->
            val r=revisions.getJSONObject(i)
            val id=r.getInt("id");val fast=r.getInt("fast")
            require(id==i+1&&fast in listOf(5,7,9)&&r.getInt("slow")==14)
            if(i==0)require(r.isNull("parent")&&fast==7) else require(r.getInt("parent")==i)
            RepiPaperCheckpoint(id,fast,id==active)
        }
    }
}
internal object RepiPaperSummary {
    fun summarize(run:RepiPaperRun):List<String>{
        val r=run.result;val net=r.mark-r.initial
        return buildList{
            add(if(net>1e-8)"期末估算权益高于初始本金" else if(net< -1e-8)"期末估算权益低于初始本金" else "期末估算权益与本金持平")
            val delta=r.mark-r.curve.last().baseline
            add(if(delta>1e-8)"本片段优于同期持有基准" else if(delta< -1e-8)"本片段弱于同期持有基准" else "与同期持有基准持平")
            if(r.halted)add("回撤门禁已触发；不可自动恢复买入")
            if(r.minimumBlocked>0)add("存在最小成交金额阻断")
            if(r.quantity>0)add("仍有虚拟残仓，期末权益不是已到账现金")
            if(r.fills.isEmpty())add("无模拟成交，不能据此确认策略有效")
            if(run.mode=="SYNTHETIC")add("合成数据仅验证机制，不能证明真实行情盈利")
            if(run.bars.size<60)add("样本不足60根，不允许本轮策略升级评估")
        }
    }
}
