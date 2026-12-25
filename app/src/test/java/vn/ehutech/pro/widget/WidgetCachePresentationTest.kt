package vn.ehutech.pro.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.ehutech.pro.data.local.VaultCacheLoad
import vn.ehutech.pro.data.model.ExamItem
import vn.ehutech.pro.data.model.ScheduleSession
import vn.ehutech.pro.data.repository.CachedRows
import vn.ehutech.pro.data.repository.ReminderCachePolicy
import java.time.LocalDateTime

class WidgetCachePresentationTest {

    @Test
    fun realHutechScheduleWithStringPeriodsAndNullStringsRemainsAvailable() {
        val payload = """
            [
              {
                "ma_hp": "CMP101",
                "ten_hp": "Lập trình di động",
                "nhom_to": "01",
                "chi_tiet_tkb": [
                  {
                    "ngay_hoc": "25/12/2026",
                    "thu": 6,
                    "tiet_bd": "1",
                    "so_tiet": "3",
                    "gio_bd": "null",
                    "gio_kt": "null",
                    "phong_hoc": "E1-05.02"
                  }
                ]
              },
              {
                "ma_hp": "CMP999",
                "ten_hp": "Môn chưa xếp lịch"
              }
            ]
        """.trimIndent()

        val state = ReminderCachePolicy.read(
            load = VaultCacheLoad.Loaded(payload, timestamp = 1_700_000_000_000L, legacy = false),
            childKey = "chi_tiet_tkb",
            dateKey = "ngay_hoc",
            dateFormat = ReminderCachePolicy.scheduleDate,
            decode = {
                listOf(
                    ScheduleSession(
                        subjectCode = "CMP101",
                        subjectName = "Lập trình di động",
                        group = "01",
                        dateStr = "25/12/2026",
                        dayOfWeek = 6,
                        startPeriod = 1,
                        numPeriods = 3,
                        startTime = "07:30",
                        endTime = "10:00",
                        room = "E1-05.02",
                        lecturer = "Nguyễn Văn A",
                    ),
                )
            },
        )

        assertTrue(state is CachedRows.Available)
        val snap = WidgetCachePresentation.build(
            schedule = state,
            exams = CachedRows.Available(emptyList<ExamItem>()),
            now = LocalDateTime.of(2026, 12, 25, 8, 0),
            mssv = "2400000001",
        )
        assertEquals("Lập trình di động", snap.subject)
        assertEquals("ĐẾN GIỜ", snap.badgeCompact)
        assertTrue(snap.badge.contains("ĐẾN GIỜ"))
    }

    @Test
    fun corruptedScheduleJsonFailsClosedAsUnreadable() {
        val state = ReminderCachePolicy.read<ScheduleSession>(
            load = VaultCacheLoad.Loaded("{not-an-array}", timestamp = 1_700_000_000_000L, legacy = false),
            childKey = "chi_tiet_tkb",
            dateKey = "ngay_hoc",
            dateFormat = ReminderCachePolicy.scheduleDate,
            decode = { emptyList() },
        )
        assertTrue(state === CachedRows.Unreadable)
    }
}
