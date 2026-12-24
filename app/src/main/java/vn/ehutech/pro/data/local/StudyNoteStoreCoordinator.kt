package vn.ehutech.pro.data.local

import vn.ehutech.pro.domain.StudyNote
import java.security.MessageDigest

/** Opaque process revision: not raw note content, scoped to one coordinator store. */
internal class NoteRevision private constructor(private val digest: String,private val sequence: Long,private val scope:Any) {
    override fun equals(other: Any?) = other is NoteRevision && scope===other.scope && digest==other.digest && sequence==other.sequence
    override fun hashCode() = 31*(31*digest.hashCode()+sequence.hashCode())+System.identityHashCode(scope)
    override fun toString() = "NoteRevision"
    companion object {
        fun of(raw:String?,sequence:Long,scope:Any):NoteRevision {
            val d=MessageDigest.getInstance("SHA-256")
            d.update(if(raw==null) 0.toByte() else 1.toByte())
            // Bind exact UTF-16 code units, not a lossy charset conversion: a lone
            // surrogate and a literal replacement character must never share a revision.
            if(raw!=null) {
                for(shift in 24 downTo 0 step 8)d.update((raw.length ushr shift).toByte())
                for(unit in raw) {
                    d.update((unit.code ushr 8).toByte())
                    d.update(unit.code.toByte())
                }
            }
            return NoteRevision(d.digest().joinToString(""){"%02x".format(it)},sequence,scope)
        }
    }
}

internal sealed class NoteLoad {
    data class Readable(val notes:List<StudyNote>,val revision:NoteRevision,val absent:Boolean):NoteLoad()
    object Unreadable:NoteLoad()
}
internal sealed class NoteMutation {
    data class Saved(val snapshot:NoteLoad.Readable):NoteMutation()
    object Conflict:NoteMutation()
    object Unreadable:NoteMutation()
    object WriteFailed:NoteMutation()
    object Invalid:NoteMutation()
}
internal interface NoteRawStore {
    /** Null only for a genuinely absent preference. Other read errors must throw. */
    fun read():String?
    /** True only for a successful synchronous commit. */
    fun commit(raw:String):Boolean
}
internal data class NoteEntry(val id:String?,val subject:String?,val note:StudyNote?)
internal interface NoteDocument {
    val entries:List<NoteEntry>
    /** Replace one known record in place preserving its unknown fields, or insert at front. */
    fun upsert(index:Int?,note:StudyNote):String
    fun remove(index:Int):String
}
internal interface NoteCodec {
    fun decode(raw:String):NoteDocument?
    fun empty():NoteDocument
}
internal class NoteProcessState {
    val lock=Any()
    val scope=Any()
    var sequence=0L
    var inconsistent=false
}
/** Process-shared lock protects all note snapshots and synchronous writes; no UI-list replacement. */
internal class StudyNoteStoreCoordinator(
    private val store:NoteRawStore, private val codec:NoteCodec, private val state:NoteProcessState
) {
    private data class Loaded(val raw:String?,val doc:NoteDocument,val snapshot:NoteLoad.Readable)
    private fun loadLocked():Loaded? {
        if(state.inconsistent)return null
        return runCatching {
            val raw=store.read()
            val doc=if(raw==null)codec.empty() else codec.decode(raw)?:return null
            val notes=doc.entries.mapNotNull{it.note}
            Loaded(raw,doc,NoteLoad.Readable(notes,NoteRevision.of(raw,state.sequence,state.scope),raw==null))
        }.getOrNull()
    }
    fun load():NoteLoad=synchronized(state.lock){loadLocked()?.snapshot?:NoteLoad.Unreadable}
    fun upsert(expected:NoteRevision,subject:String,content:String,newId:String,updatedAtMs:Long):NoteMutation=synchronized(state.lock){
        val clean=subject.trim().ifEmpty{"Ghi chú chung"}
        val body=content.trim()
        if(body.isEmpty()||newId.isBlank()||updatedAtMs<0)return NoteMutation.Invalid
        val current=loadLocked()?:return NoteMutation.Unreadable
        if(expected!=current.snapshot.revision)return NoteMutation.Conflict
        val matches=current.doc.entries.indices.filter{current.doc.entries[it].subject?.trim()?.equals(clean,ignoreCase=true)==true}
        if(matches.size>1)return NoteMutation.Conflict
        val index=matches.singleOrNull()
        val existing=index?.let{current.doc.entries[it].note?:return NoteMutation.Conflict}
        val id=existing?.id?:newId
        if(current.doc.entries.indices.any{it!=index&&current.doc.entries[it].id==id})return NoteMutation.Conflict
        val next=StudyNote(id,clean,body,updatedAtMs)
        val raw=runCatching{current.doc.upsert(index,next)}.getOrNull()?:return NoteMutation.Unreadable
        commit(current,raw)
    }
    fun remove(expected:NoteRevision,id:String):NoteMutation=synchronized(state.lock){
        if(id.isBlank())return NoteMutation.Invalid
        val current=loadLocked()?:return NoteMutation.Unreadable
        if(expected!=current.snapshot.revision)return NoteMutation.Conflict
        val indices=current.doc.entries.indices.filter{current.doc.entries[it].id==id}
        if(indices.size!=1)return NoteMutation.Conflict
        val i=indices.single()
        if(current.doc.entries[i].note==null)return NoteMutation.Conflict
        val raw=runCatching{current.doc.remove(i)}.getOrNull()?:return NoteMutation.Unreadable
        commit(current,raw)
    }
    private fun commit(before:Loaded,raw:String):NoteMutation {
        // Validate encoding before any write; re-check current raw under shared lock.
        val doc=runCatching{codec.decode(raw)}.getOrNull()?:return NoteMutation.Unreadable
        val same=runCatching{store.read()==before.raw}.getOrDefault(false)
        if(!same)return NoteMutation.Conflict
        if(state.sequence==Long.MAX_VALUE)return NoteMutation.WriteFailed
        val saved=runCatching{store.commit(raw)}.getOrDefault(false)
        if(!saved){state.inconsistent=true;return NoteMutation.WriteFailed}
        if(!runCatching{store.read()==raw}.getOrDefault(false)){state.inconsistent=true;return NoteMutation.WriteFailed}
        state.sequence++
        return NoteMutation.Saved(NoteLoad.Readable(doc.entries.mapNotNull{it.note},NoteRevision.of(raw,state.sequence,state.scope),false))
    }
}
