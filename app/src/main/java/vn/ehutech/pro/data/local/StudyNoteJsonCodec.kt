package vn.ehutech.pro.data.local

import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import vn.ehutech.pro.domain.StudyNote

/** Android org.json preserves every untargeted entry and all unknown fields of the updated object. */
internal object StudyNoteJsonCodec:NoteCodec {
    override fun empty():NoteDocument=Doc(JSONArray())
    override fun decode(raw:String):NoteDocument?=runCatching {
        if(raw.isBlank())return null
        val parser=JSONTokener(raw)
        val parsed=parser.nextValue() as? JSONArray?:return null
        if(parser.nextClean()!=0.toChar())return null
        // Legacy writer always emitted JSONArray.toString(). Reject lenient-token or noncanonical
        // variants instead of rewriting data whose original representation cannot be preserved.
        if(parsed.toString()!=raw)return null
        Doc(parsed)
    }.getOrNull()
    private fun entry(value:Any?):NoteEntry {
        val o=value as? JSONObject?:return NoteEntry(null,null,null)
        val id=(o.opt("id") as? String)?.takeIf{it.isNotBlank()}
        val subject=(o.opt("subject") as? String)?.takeIf{it.isNotBlank()}
        val content=o.opt("content") as? String
        val at=o.opt("updatedAtMs")
        val ms=when(at){is Long->at;is Int->at.toLong();else->null}
        val note=if(id!=null&&subject!=null&&content!=null&&ms!=null&&ms>=0)StudyNote(id,subject,content,ms) else null
        return NoteEntry(id,subject,note)
    }
    private class Doc(private val array:JSONArray):NoteDocument {
        override val entries=List(array.length()){entry(array.opt(it))}
        private fun setNote(o:JSONObject,n:StudyNote):JSONObject=o.put("id",n.id).put("subject",n.subject)
            .put("content",n.content).put("updatedAtMs",n.updatedAtMs)
        override fun upsert(index:Int?,note:StudyNote):String {
            val out=JSONArray()
            if(index==null)out.put(setNote(JSONObject(),note))
            for(i in 0 until array.length()){
                val value=array.opt(i)
                out.put(if(i==index)setNote(JSONObject((value as JSONObject).toString()),note) else value)
            }
            return out.toString()
        }
        override fun remove(index:Int):String {
            val out=JSONArray()
            for(i in 0 until array.length())if(i!=index)out.put(array.opt(i))
            return out.toString()
        }
    }
}
