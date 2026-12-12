package de.kango99w.orbitadmin

import org.junit.Assert.*
import org.junit.Test

class RepiCostMathTest {
    @Test fun longSeparateFees(){
        val x=RepiCostMath.estimate(false,100.0,110.0,2.0,0.1,0.2,0.5)!!
        assertEquals(20.0,x.gross,1e-9);assertEquals(0.2,x.entryFee,1e-9);assertEquals(0.44,x.exitFee,1e-9)
        assertEquals(18.86,x.net,1e-9)
        assertEquals(0.0,RepiCostMath.estimate(false,100.0,x.breakEven,2.0,0.1,0.2,0.5)!!.net,1e-8)
    }
    @Test fun shortSeparateFees(){
        val x=RepiCostMath.estimate(true,100.0,90.0,2.0,0.1,0.2,0.5)!!
        assertEquals(18.94,x.net,1e-9)
        assertEquals(0.0,RepiCostMath.estimate(true,100.0,x.breakEven,2.0,0.1,0.2,0.5)!!.net,1e-8)
    }
    @Test fun riskCostsAreScenarioSpecific(){
        val r=RepiCostMath.risk(false,100.0,95.0,112.0,1.0,0.15,0.15,0.1,0.7)!!
        assertEquals(-5.3925,r.stop.net,1e-9);assertEquals(10.982,r.target.net,1e-9)
        assertEquals(10.982/5.3925,r.rewardRisk!!,1e-9)
    }
    @Test fun rejectsWrongDirectionAndInvalidNumbers(){
        assertNull(RepiCostMath.risk(true,100.0,95.0,90.0,1.0,0.1,0.1,0.0,0.0))
        assertNull(RepiCostMath.estimate(false,100.0,110.0,0.0,0.1,0.1,0.0))
        assertNull(RepiCostMath.estimate(false,100.0,110.0,1.0,Double.NaN,0.1,0.0))
        assertNull(RepiCostMath.estimate(false,100.0,110.0,1.0,-0.1,0.1,0.0))
    }
    @Test fun shortRiskWithFundingCredit(){
        val r=RepiCostMath.risk(true,100.0,105.0,90.0,1.0,0.1,0.2,-0.1,-0.2)!!
        assertEquals(-5.21,r.stop.net,1e-9);assertEquals(9.92,r.target.net,1e-9)
        assertEquals(9.92/5.21,r.rewardRisk!!,1e-9)
    }
    @Test fun zeroCostsHaveExactReferenceBreakEven(){
        val r=RepiCostMath.estimate(false,100.0,100.0,1.0,0.0,0.0,0.0)!!
        assertEquals(0.0,r.net,1e-9);assertEquals(100.0,r.breakEven,1e-9)
    }
    @Test fun unprofitableTargetHasNoPositiveRatio(){
        assertNull(RepiCostMath.risk(false,100.0,99.0,100.01,1.0,0.15,0.15,0.0,0.0)!!.rewardRisk)
    }
}
