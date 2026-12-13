package de.kango99w.orbitadmin

internal data class RepiAssistCount(val policy:String,val above:Int,val equal:Int,val below:Int){
    val comparable:Int get()=above+equal+below
}

// Counts of historical per-asset mean fold returns versus their own CASH
// reference. No live signal, portfolio aggregation, or independent evidence.
internal fun repiAssistCounts(results:List<RepiCampaignResult>):List<RepiAssistCount>{
    val usable=results.filter{!it.warning && it.returns["CASH"]?.isFinite()==true}
    val names=usable.flatMap{it.returns.keys}.filter{it!="CASH"}.distinct().sorted()
    return names.mapNotNull{name->
        val pairs=usable.mapNotNull{r->
            val value=r.returns[name]?.takeIf{it.isFinite()}?:return@mapNotNull null
            value.compareTo(r.returns.getValue("CASH"))
        }
        if(pairs.isEmpty())null else RepiAssistCount(name,pairs.count{it>0},pairs.count{it==0},pairs.count{it<0})
    }
}
