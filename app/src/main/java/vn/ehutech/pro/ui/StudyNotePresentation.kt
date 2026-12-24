package vn.ehutech.pro.ui

import vn.ehutech.pro.data.local.NoteLoad
import vn.ehutech.pro.data.local.NoteMutation
import vn.ehutech.pro.data.local.NoteRevision
import vn.ehutech.pro.domain.StudyNote

enum class StudyNoteActionResult(val message:String?) {
    SAVED(null),
    CONFLICT("Ghi chú đã thay đổi. Mở lại mục Ôn tập để làm mới; bản nháp vẫn giữ."),
    UNREADABLE("Không đọc được kho ghi chú. Chưa lưu; dữ liệu hiện có vẫn giữ."),
    WRITE_FAILED("Không thể xác nhận đã lưu ghi chú. Bản nháp vẫn giữ."),
    INVALID("Nội dung ghi chú không hợp lệ.")
}

data class StudyNoteDraft(val subject:String,val content:String)
data class StudyNoteEditorRecovery(val draft:StudyNoteDraft,val importOrigin:StudyNoteDraft?)

object StudyNoteDraftPolicy {
    fun clearSubmitted(result:StudyNoteActionResult,submitted:StudyNoteDraft,current:StudyNoteDraft):Boolean =
        result==StudyNoteActionResult.SAVED&&submitted==current
    fun clearImported(result:StudyNoteActionResult,origin:StudyNoteDraft?,pending:StudyNoteDraft?):Boolean =
        result==StudyNoteActionResult.SAVED&&origin!=null&&origin===pending
}

/** UI can carry the exact displayed token but cannot manufacture or inspect it. */
class StudyNoteUiRevision internal constructor(internal val core:NoteRevision)

/** Only a verified readable snapshot or Saved outcome may change notes/revision. */
internal class StudyNotePresentation {
    var notes:List<StudyNote> = emptyList(); private set
    var revision:NoteRevision?=null; private set
    var issue:StudyNoteActionResult?=null; private set
    fun load(value:NoteLoad){
        when(value){
            is NoteLoad.Readable->{notes=value.notes;revision=value.revision;issue=null}
            NoteLoad.Unreadable->{revision=null;issue=StudyNoteActionResult.UNREADABLE}
        }
    }
    fun result(value:NoteMutation):StudyNoteActionResult {
        val result=when(value){
            is NoteMutation.Saved->{load(value.snapshot);StudyNoteActionResult.SAVED}
            NoteMutation.Conflict->StudyNoteActionResult.CONFLICT
            NoteMutation.Unreadable->StudyNoteActionResult.UNREADABLE
            NoteMutation.WriteFailed->StudyNoteActionResult.WRITE_FAILED
            NoteMutation.Invalid->StudyNoteActionResult.INVALID
        }
        if(result!=StudyNoteActionResult.SAVED){
            issue=result
            if(result==StudyNoteActionResult.UNREADABLE||result==StudyNoteActionResult.WRITE_FAILED)revision=null
        }
        return result
    }

}
