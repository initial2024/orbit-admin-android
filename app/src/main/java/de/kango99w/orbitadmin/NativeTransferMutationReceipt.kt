package de.kango99w.orbitadmin

import org.json.JSONObject

internal object NativeTransferMutationReceipt {
    fun confirmedDeletion(id:String,value:JSONObject?):Boolean =
        value!=null && value.opt("id")==id && value.opt("deleted")==true && value.opt("refund_applied") is Boolean

    fun delete(id:String,response:NativeDeviceClient.Response):String = when {
        response.status==200 && confirmedDeletion(id,response.value) ->
            if(response.value?.opt("refund_applied")==true)
                "服务器已确认文件删除并返还符合条件的额度；正在重新核验实际余量。"
            else "服务器已确认文件删除；未返还已消耗额度，正在刷新实际余量。"
        response.status==401 -> "设备授权已失效，删除结果未确认。"
        response.status==403 -> "服务器拒绝操作，删除未确认。"
        response.status==404 -> "服务器未找到该文件或删除接口暂不可用；不视为删除成功。请刷新核对。"
        response.status==429 -> "请求受到限制；删除未确认，请刷新核对。"
        else -> "服务器删除结果未确认（HTTP ${response.status}）；不自动重试。请刷新核对。"
    }

    fun cleanup(status:Int,value:JSONObject?):String = when {
        status==200 && value!=null && value.opt("cancelled")==true && value.optJSONObject("refund")?.opt("applied") is Boolean ->
            if(value.optJSONObject("refund")?.opt("applied")==true)
                "服务器已确认未完成上传清理，并返还符合条件的额度。"
            else "服务器已确认未完成上传清理；未返还已消耗额度。"
        else -> "服务器清理结果未确认（HTTP $status）；请刷新账号文件空间，勿重复创建。"
    }
}
