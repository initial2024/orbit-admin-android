package de.kango99w.orbitadmin

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class NativeTransferMutationReceiptTest {
    private val id="q".repeat(32)
    private fun response(status:Int=200,value:JSONObject?=null)=NativeDeviceClient.Response(status,value,null)
    @Test fun onlyExactServerAcknowledgementConfirmsDeletion(){
        val valid=JSONObject().put("id",id).put("deleted",true).put("refund_applied",false)
        assertTrue(NativeTransferMutationReceipt.confirmedDeletion(id,valid))
        assertTrue(NativeTransferMutationReceipt.delete(id,response(value=valid)).contains("服务器已确认文件删除"))
        assertFalse(NativeTransferMutationReceipt.confirmedDeletion("other",valid))
        for(v in listOf(null,JSONObject().put("deleted",true),JSONObject().put("id",id).put("deleted","true").put("refund_applied",false),JSONObject().put("id",id).put("deleted",true))){
            assertFalse(NativeTransferMutationReceipt.confirmedDeletion(id,v))
            assertTrue(NativeTransferMutationReceipt.delete(id,response(value=v)).contains("未确认"))
        }
        assertTrue(NativeTransferMutationReceipt.delete(id,response(404)).contains("不视为删除成功"))
        assertTrue(NativeTransferMutationReceipt.delete(id,response(503)).contains("未确认"))
        assertTrue(NativeTransferMutationReceipt.delete(id,response(401)).contains("授权"))
    }
    @Test fun cleanupRequiresConfirmedServerRefundResult(){
        val valid=JSONObject().put("cancelled",true).put("refund",JSONObject().put("applied",true))
        assertTrue(NativeTransferMutationReceipt.cleanup(200,valid).contains("服务器已确认"))
        assertTrue(NativeTransferMutationReceipt.cleanup(200,null).contains("未确认"))
        assertTrue(NativeTransferMutationReceipt.cleanup(503,valid).contains("未确认"))
        assertTrue(NativeTransferMutationReceipt.cleanup(200,JSONObject().put("cancelled",true)).contains("未确认"))
    }
}
