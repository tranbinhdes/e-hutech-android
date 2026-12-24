package vn.ehutech.pro.ui

/** VM-owned, process-local editor identity. A new version is created on every actual edit. */
class StudyNoteEditor internal constructor(val id:Long,val version:Long,val draft:StudyNoteDraft,val imported:Boolean)
class StudyFileReservation internal constructor(internal val displayed:StudyNoteUiRevision?)

/** Main-looper-only state; no disk/account/transport or implicit retries. */
internal class StudyNoteDraftBook {
    private val slots=linkedMapOf<Long,StudyNoteEditor>()
    private val inFlight=mutableMapOf<Long,StudyNoteEditor>()
    private var serial=0L
    private var activeId:Long?=null
    private var reservation:StudyFileReservation?=null
    private var parsing=false
    private val cap=8
    val active:StudyNoteEditor? get()=activeId?.let{slots[it]}
    val count:Int get()=slots.size
    val importing:Boolean get()=reservation!=null
    val hasImported:Boolean get()=slots.values.any{it.imported}
    val activeSaving:Boolean get()=activeId?.let{inFlight.containsKey(it)}?:false
    private fun create(draft:StudyNoteDraft,imported:Boolean):StudyNoteEditor? {
        if(serial==Long.MAX_VALUE||slots.size>=cap-(if(reservation!=null)1 else 0))return null
        val editor=StudyNoteEditor(++serial,0,draft,imported)
        slots[editor.id]=editor;activeId=editor.id;return editor
    }
    fun open():StudyNoteEditor?=active?:create(StudyNoteDraft("",""),false)
    fun edit(id:Long,subject:String?=null,content:String?=null):Boolean {
        val old=active?:return false
        if(old.id!=id||old.version==Long.MAX_VALUE)return false
        val draft=StudyNoteDraft(subject?:old.draft.subject,content?:old.draft.content)
        if(draft==old.draft)return true
        slots[id]=StudyNoteEditor(old.id,old.version+1,draft,old.imported)
        return true
    }
    fun next():Boolean {
        val id=activeId?:return false
        val ids=slots.keys.toList()
        if(ids.size<2)return false
        activeId=ids[(ids.indexOf(id)+1)%ids.size];return true
    }
    fun beginSubmit(exact:StudyNoteEditor):Boolean {
        if(slots[exact.id]!==exact||inFlight.containsKey(exact.id)||exact.draft.content.isBlank())return false
        inFlight[exact.id]=exact;return true
    }
    fun finish(exact:StudyNoteEditor,result:StudyNoteActionResult):Boolean {
        if(inFlight[exact.id]!==exact)return false
        inFlight.remove(exact.id)
        if(result!=StudyNoteActionResult.SAVED||slots[exact.id]!==exact)return false
        slots.remove(exact.id)
        if(activeId==exact.id)activeId=slots.keys.firstOrNull()
        return true
    }
    fun reserve(displayed:StudyNoteUiRevision?):StudyFileReservation? {
        if(reservation!=null||hasImported||slots.size>=cap||serial==Long.MAX_VALUE)return null
        return StudyFileReservation(displayed).also{reservation=it;parsing=false}
    }
    fun beginParse():StudyFileReservation? {
        val r=reservation?:return null
        if(parsing)return null
        parsing=true;return r
    }
    fun cancel(exact:StudyFileReservation):Boolean {
        if(reservation!==exact)return false
        reservation=null;parsing=false;return true
    }
    fun parsed(exact:StudyFileReservation,draft:StudyNoteDraft):StudyNoteEditor? {
        if(reservation!==exact||!parsing)return null
        reservation=null;parsing=false
        if(draft.content.isBlank())return null
        return create(draft,true)
    }
}
