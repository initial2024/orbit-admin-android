package de.kango99w.orbitadmin

import org.json.JSONArray

/** Signed REST inbox metadata. Do not silently convert malformed rows into an
 * empty inbox, or bind details to duplicate identities. Unknown extra fields
 * are allowed for additive server upgrades. */
object NativeInboxRows {
    private fun clean(s:String,max:Int)=s.filter { !it.isISOControl() &&
        Character.getType(it)!=Character.FORMAT.toInt() }.take(max)

    fun mailboxes(data:JSONArray?):List<NativeMailboxRow>? {
        if(data==null || data.length()>25)return null
        val seen=HashSet<String>()
        return (0 until data.length()).map { i ->
            val row=data.optJSONObject(i) ?: return null
            val id=row.opt("id") as? String ?: return null
            val address=row.opt("address") as? String ?: return null
            val protected=row.opt("protected") as? Boolean ?: return null
            if(!NativeInboxPolicy.isSafeId(id)||!seen.add(id)||address.isBlank()||address.length>254)return null
            val safeAddress=clean(address,254)
            if(safeAddress!=address)return null
            NativeMailboxRow(id,safeAddress,protected)
        }
    }

    fun messages(data:JSONArray?,formatTime:(Long)->String):List<NativeMailRow>? {
        if(data==null||data.length()>30)return null
        val seen=HashSet<String>()
        return (0 until data.length()).map { i ->
            val row=data.optJSONObject(i) ?: return null
            val id=row.opt("id") as? String ?: return null
            val sender=row.opt("sender") as? String ?: return null
            val subject=row.opt("subject") as? String ?: return null
            val time=row.opt("received_at") as? Number ?: return null
            val stamp=time.toLong()
            if(!NativeInboxPolicy.isSafeId(id)||!seen.add(id)||stamp !in 0..4102444800000L||
                time.toDouble()!=stamp.toDouble())return null
            NativeMailRow(id,clean(sender,160),clean(subject,160),formatTime(stamp))
        }
    }
}
