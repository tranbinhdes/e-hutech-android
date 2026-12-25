package vn.ehutech.pro.data.repository

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import vn.ehutech.pro.data.local.CryptoVault
import vn.ehutech.pro.data.model.ApiHealthMetrics
import vn.ehutech.pro.data.model.AttendanceLogItem
import vn.ehutech.pro.data.model.CampusLocation
import vn.ehutech.pro.data.model.ClassStudent
import vn.ehutech.pro.data.model.CourseGrade
import vn.ehutech.pro.data.model.CourseSection
import vn.ehutech.pro.data.model.ExamItem
import vn.ehutech.pro.data.model.PortalNotice
import vn.ehutech.pro.data.model.SavedAccount
import vn.ehutech.pro.data.model.ScheduleSession
import vn.ehutech.pro.data.model.SemesterGrades
import vn.ehutech.pro.data.model.SemesterOption
import vn.ehutech.pro.data.remote.HutechApiClient
import vn.ehutech.pro.data.remote.HutechPortalClient
import vn.ehutech.pro.domain.AcademicAnalyzer
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.UUID

sealed class RepoResult<out T> {
    data class Success<T>(val data: T, val fromCache: Boolean = false) : RepoResult<T>()
    data class Error(val message: String) : RepoResult<Nothing>()
}

class HutechRepository(
    val vault: CryptoVault,
    val apiClient: HutechApiClient = HutechApiClient(),
    val portalClient: HutechPortalClient = HutechPortalClient(),
) {
    private val reauthMutex = Mutex()

    suspend fun login(username: String, password: String): RepoResult<SavedAccount> {
        val cleanUser = username.trim()
        if (cleanUser.isBlank() || password.isBlank()) {
            return RepoResult.Error("Vui lòng nhập đầy đủ MSSV và mật khẩu.")
        }
        val deviceUuid = UUID.randomUUID().toString()
        val resp = apiClient.login(cleanUser, password, deviceUuid)
        if (!resp.ok) {
            return RepoResult.Error(resp.errorMessage.ifBlank { "Đăng nhập thất bại. Kiểm tra lại MSSV/mật khẩu." })
        }

        return runCatching {
            val json = JSONObject(resp.body)
            val token = extractToken(json)
            if (token.isNullOrBlank()) {
                return RepoResult.Error("Tài khoản hoặc mật khẩu không đúng.")
            }
            val data = json.optJSONObject("data")
            val oldRes = json.optJSONObject("old_login_info")?.optJSONObject("result")
            val fullName = data?.optString("ho_ten").orEmpty()
                .ifBlank { oldRes?.optString("Ho_Ten").orEmpty() }
                .ifBlank { cleanUser }
            val email = data?.optString("email").orEmpty().ifBlank { oldRes?.optString("email").orEmpty() }
            val phone = data?.optString("so_dien_thoai").orEmpty()
            val classCode = data?.optString("ten_lop").orEmpty().ifBlank { data?.optString("lop").orEmpty() }
            val faculty = data?.optString("ten_khoa").orEmpty().ifBlank { AcademicAnalyzer.inferFacultyFromMssv(cleanUser) }
            val major = data?.optString("ten_nganh").orEmpty()
            val cohort = AcademicAnalyzer.inferCohortFromMssv(cleanUser)

            val account = SavedAccount(
                username = cleanUser,
                password = password,
                deviceUuid = deviceUuid,
                token = token,
                fullName = fullName,
                email = email,
                phone = phone,
                classCode = classCode,
                faculty = faculty,
                major = major,
                cohort = cohort,
                isDemo = false,
            )
            vault.saveAccount(account, setActive = true)
            RepoResult.Success(account)
        }.getOrElse { err ->
            if (err is vn.ehutech.pro.data.local.VaultEncryptionException) {
                RepoResult.Error("Không thể mã hóa và lưu thông tin đăng nhập an toàn trên thiết bị.")
            } else {
                RepoResult.Error("Không thể phân tích phản hồi đăng nhập từ HUTECH.")
            }
        }
    }

    private suspend fun refreshToken(account: SavedAccount, failedToken: String): String? = reauthMutex.withLock {
        if (account.password.isBlank()) return@withLock null
        val latest = currentToken(account)
        if (latest.isNotBlank() && latest != failedToken) return@withLock latest
        val resp = apiClient.login(account.username, account.password, account.deviceUuid)
        if (!resp.ok) return@withLock null
        val newToken = runCatching { extractToken(JSONObject(resp.body)) }.getOrNull()
        if (!newToken.isNullOrBlank()) {
            runCatching { vault.updateToken(account.username, newToken) }
        }
        newToken
    }

    private fun currentToken(account: SavedAccount): String =
        vault.getAccounts().firstOrNull { it.username == account.username }?.token?.ifBlank { account.token } ?: account.token

    internal fun loadCachedScheduleState(account: SavedAccount): CachedRows<ScheduleSession> =
        ReminderCachePolicy.read(vault.getCachedJsonState("tkb_${account.username}", Long.MAX_VALUE),
            "chi_tiet_tkb", "ngay_hoc", ReminderCachePolicy.scheduleDate, ::parseTimetable)

    internal fun loadCachedExamsState(account: SavedAccount): CachedRows<ExamItem> =
        ReminderCachePolicy.read(vault.getCachedJsonState("exams_${account.username}", Long.MAX_VALUE),
            "lich_thi", "ngay_thi", ReminderCachePolicy.examDate, ::parseExams)

    fun loadCachedSchedule(account: SavedAccount): List<ScheduleSession> {
        val raw = vault.getCachedJson("tkb_${account.username}", Long.MAX_VALUE) ?: return emptyList()
        return parseTimetable(raw)
    }

    fun loadCachedExams(account: SavedAccount): List<ExamItem> {
        val raw = vault.getCachedJson("exams_${account.username}", Long.MAX_VALUE) ?: return emptyList()
        return parseExams(raw)
    }

    fun loadCachedGrades(account: SavedAccount): List<SemesterGrades> {
        val raw = vault.getCachedJson("grades_${account.username}", Long.MAX_VALUE) ?: return emptyList()
        return parseGrades(raw)
    }

    suspend fun fetchSchedule(account: SavedAccount, forceRefresh: Boolean = false): RepoResult<List<ScheduleSession>> {
        val cacheKey = "tkb_${account.username}"
        if (!forceRefresh) {
            vault.getCachedJson(cacheKey, CACHE_TKB_MS)?.let { cached ->
                val parsed = parseTimetable(cached)
                if (parsed.isNotEmpty()) return RepoResult.Success(parsed, fromCache = true)
            }
        }

        val cacheTicket = vault.beginCacheWrite(account)
        val tok = currentToken(account)
        val resp = apiClient.getTimetable(tok) { refreshToken(account, tok) }
        if (!resp.ok) {
            vault.getCachedJson(cacheKey, Long.MAX_VALUE)?.let { stale ->
                return RepoResult.Success(parseTimetable(stale), fromCache = true)
            }
            return RepoResult.Error(resp.errorMessage)
        }

        val isValidArray = runCatching { JSONArray(resp.body); true }.getOrDefault(false)
        if (!isValidArray) {
            vault.getCachedJson(cacheKey, Long.MAX_VALUE)?.let { stale ->
                return RepoResult.Success(parseTimetable(stale), fromCache = true)
            }
            return RepoResult.Error("Dữ liệu thời khóa biểu không hợp lệ.")
        }
        val parsed = parseTimetable(resp.body)
        vault.saveCachedJson(cacheKey, resp.body, cacheTicket)
        return RepoResult.Success(parsed)
    }

    suspend fun fetchExams(account: SavedAccount, forceRefresh: Boolean = false): RepoResult<List<ExamItem>> {
        val cacheKey = "exams_${account.username}"
        if (!forceRefresh) {
            vault.getCachedJson(cacheKey, CACHE_LONG_MS)?.let { cached ->
                return RepoResult.Success(parseExams(cached), fromCache = true)
            }
        }

        val cacheTicket = vault.beginCacheWrite(account)
        val tok = currentToken(account)
        val resp = apiClient.getExams(tok) { refreshToken(account, tok) }
        if (!resp.ok) {
            vault.getCachedJson(cacheKey, Long.MAX_VALUE)?.let { stale ->
                return RepoResult.Success(parseExams(stale), fromCache = true)
            }
            return RepoResult.Error(resp.errorMessage)
        }
        val isValidArray = runCatching { JSONArray(resp.body); true }.getOrDefault(false)
        if (!isValidArray) {
            vault.getCachedJson(cacheKey, Long.MAX_VALUE)?.let { stale ->
                return RepoResult.Success(parseExams(stale), fromCache = true)
            }
            return RepoResult.Error("Dữ liệu lịch thi không hợp lệ.")
        }
        val parsed = parseExams(resp.body)
        vault.saveCachedJson(cacheKey, resp.body, cacheTicket)
        return RepoResult.Success(parsed)
    }

    suspend fun fetchGrades(account: SavedAccount, forceRefresh: Boolean = false): RepoResult<List<SemesterGrades>> {
        val cacheKey = "grades_${account.username}"
        if (!forceRefresh) {
            vault.getCachedJson(cacheKey, CACHE_LONG_MS)?.let { cached ->
                return RepoResult.Success(parseGrades(cached), fromCache = true)
            }
        }

        val cacheTicket = vault.beginCacheWrite(account)
        val tok = currentToken(account)
        val resp = apiClient.getGrades(tok) { refreshToken(account, tok) }
        if (!resp.ok) {
            vault.getCachedJson(cacheKey, Long.MAX_VALUE)?.let { stale ->
                return RepoResult.Success(parseGrades(stale), fromCache = true)
            }
            return RepoResult.Error(resp.errorMessage)
        }
        val isValidArray = runCatching { JSONArray(resp.body); true }.getOrDefault(false)
        if (!isValidArray) {
            vault.getCachedJson(cacheKey, Long.MAX_VALUE)?.let { stale ->
                return RepoResult.Success(parseGrades(stale), fromCache = true)
            }
            return RepoResult.Error("Dữ liệu bảng điểm không hợp lệ.")
        }
        val parsed = parseGrades(resp.body)
        vault.saveCachedJson(cacheKey, resp.body, cacheTicket)
        return RepoResult.Success(parsed)
    }

    suspend fun fetchSemesters(account: SavedAccount): RepoResult<List<SemesterOption>> {
        val tok = currentToken(account)
        val resp = apiClient.getSemesters(tok) { refreshToken(account, tok) }
        if (!resp.ok) return RepoResult.Error(resp.errorMessage)
        return RepoResult.Success(parseSemesters(resp.body))
    }

    suspend fun fetchCourseSections(account: SavedAccount, semesterCode: String): RepoResult<List<CourseSection>> {
        val tok = currentToken(account)
        val resp = apiClient.searchCourseSections(tok, listOf(semesterCode)) { refreshToken(account, tok) }
        if (!resp.ok) return RepoResult.Error(resp.errorMessage)
        return RepoResult.Success(parseCourseSections(resp.body, semesterCode))
    }

    suspend fun fetchCourseAttendance(account: SavedAccount, keyCheck: String): RepoResult<List<AttendanceLogItem>> {
        val tok = currentToken(account)
        val resp = apiClient.getCourseAttendance(tok, keyCheck) { refreshToken(account, tok) }
        if (!resp.ok) return RepoResult.Error(resp.errorMessage)
        return RepoResult.Success(parseAttendanceLogs(resp.body))
    }

    suspend fun fetchCourseStudents(account: SavedAccount, keyCheck: String): RepoResult<List<ClassStudent>> {
        val tok = currentToken(account)
        val resp = apiClient.getCourseStudents(tok, keyCheck) { refreshToken(account, tok) }
        if (!resp.ok) return RepoResult.Error(resp.errorMessage)
        return RepoResult.Success(parseClassStudents(resp.body))
    }

    /**
     * Lấy mã lớp thật (vd: 25DTHJA1 -> VJIT) từ danh sách lớp học phần và cập nhật chuẩn Khoa/Viện cho tài khoản.
     */
    suspend fun enrichAccountFromClassRoster(account: SavedAccount, sections: List<CourseSection>): SavedAccount {
        if (sections.isEmpty()) return account
        val firstKey = sections.firstOrNull { it.keyCheck.isNotBlank() }?.keyCheck ?: return account
        val stuRes = fetchCourseStudents(account, firstKey)
        if (stuRes !is RepoResult.Success) return account
        val me = stuRes.data.firstOrNull { it.mssv.equals(account.username, ignoreCase = true) } ?: return account
        val realClass = me.classCode.trim()
        if (realClass.isBlank()) return account

        val latest = vault.getAccounts().firstOrNull { it.username == account.username } ?: return account
        val parsed = AcademicAnalyzer.parseHutechClassCode(realClass)
        val updated = latest.copy(
            classCode = realClass,
            faculty = parsed?.facultyName?.ifBlank { latest.faculty } ?: latest.faculty,
            major = parsed?.majorName?.ifBlank { latest.major } ?: latest.major,
            cohort = parsed?.cohort?.ifBlank { latest.cohort } ?: latest.cohort,
        )
        runCatching {
            vault.saveAccount(updated, setActive = vault.getActiveUsername() == account.username)
        }
        return updated
    }

    data class AttendanceSubmitOutcome(
        val message: String,
        val keyCheckHint: String = "",
        val subjectCodeHint: String = "",
        val subjectNameHint: String = "",
    )

    suspend fun submitAttendance(account: SavedAccount, code: String, campus: CampusLocation): RepoResult<AttendanceSubmitOutcome> {
        if (account.isDemo) {
            return RepoResult.Error("Tài khoản demo không thể điểm danh thật.")
        }
        val cleanCode = AcademicAnalyzer.extractAttendanceCode(code)
            ?: return RepoResult.Error("Mã điểm danh phải gồm đúng 4 chữ số.")
        val tok = currentToken(account)
        val resp = apiClient.submitAttendance(tok, cleanCode, account.deviceUuid, campus) {
            refreshToken(account, tok)
        }
        if (!resp.ok) return RepoResult.Error(resp.errorMessage)
        val rawBody = resp.body.trim()
        if (rawBody.isBlank()) {
            return RepoResult.Error("Máy chủ không trả về xác nhận điểm danh hợp lệ.")
        }
        val obj = runCatching { JSONObject(rawBody) }.getOrNull()
            ?: return RepoResult.Error("Phản hồi điểm danh từ máy chủ không hợp lệ.")
        if (obj.has("statusCode")) {
            val sc = obj.optInt("statusCode", -1)
            if (sc !in 200..299) {
                val err = obj.optJSONObject("reasons")?.optString("message").orEmpty()
                    .ifBlank { obj.optString("message").takeUnless { it == "null" }.orEmpty() }
                return RepoResult.Error(err.ifBlank { "Điểm danh thất bại (mã $sc)." })
            }
        }
        if ((obj.has("success") && !obj.optBoolean("success", false)) ||
            (obj.has("isSuccess") && !obj.optBoolean("isSuccess", false)) ||
            (obj.has("error") && obj.optBoolean("error", false))
        ) {
            val err = obj.optJSONObject("reasons")?.optString("message").orEmpty()
                .ifBlank { obj.optString("message").takeUnless { it == "null" }.orEmpty() }
            return RepoResult.Error(err.ifBlank { "Điểm danh thất bại." })
        }
        val msg = obj.optString("message").takeIf { it.isNotBlank() && it != "null" }
            ?: "Điểm danh thành công (đã xác nhận từ máy chủ)."
        val payload = obj.optJSONObject("data") ?: obj.optJSONObject("result") ?: obj
        val keyHint = payload.optClean("key_check", "key_lop_hoc_phan")
            .ifBlank { obj.optClean("key_check", "key_lop_hoc_phan") }
        val codeHint = payload.optClean("ma_mon_hoc", "ma_hp")
            .ifBlank { obj.optClean("ma_mon_hoc", "ma_hp") }
        val nameHint = payload.optClean("ten_mon_hoc", "ten_hp", "mon_hoc")
            .ifBlank { obj.optClean("ten_mon_hoc", "ten_hp", "mon_hoc") }
        return RepoResult.Success(
            AttendanceSubmitOutcome(
                message = msg,
                keyCheckHint = keyHint,
                subjectCodeHint = codeHint,
                subjectNameHint = nameHint,
            ),
        )
    }

    suspend fun fetchPortalNotices(
        categoryKey: String,
        forceRefresh: Boolean = false,
        customSource: vn.ehutech.pro.data.remote.PortalSource? = null,
    ): List<PortalNotice> = portalClient.fetchNotices(categoryKey, forceRefresh, customSource, includePublicationDates = true)

    suspend fun pingApi(): ApiHealthMetrics = apiClient.ping()

    // ==================== Parsers ====================

    private fun extractToken(json: JSONObject): String? {
        val oldToken = json.optJSONObject("old_login_info")?.optString("token").orEmpty()
        if (oldToken.isNotBlank()) return oldToken
        val direct = json.optString("token").orEmpty()
        return direct.ifBlank { null }
    }

    private data class LecturerEntry(
        val name: String,
        val staffCode: String,
        val birthYear2: String?,
    )

    private fun normalizePersonName(name: String): String =
        name.trim().replace(Regex("\\s+"), " ").lowercase()

    private fun formatLecturerWithDup(entry: LecturerEntry, duplicateNames: Set<String>): String {
        val norm = normalizePersonName(entry.name)
        return if (norm in duplicateNames && !entry.birthYear2.isNullOrBlank()) {
            "${entry.name} (${entry.birthYear2})"
        } else {
            entry.name
        }
    }

    private fun parseTimetable(raw: String): List<ScheduleSession> = runCatching {
        val arr = JSONArray(raw)
        data class RawSession(
            val subjectCode: String,
            val subjectName: String,
            val group: String,
            val dateStr: String,
            val dayOfWeek: Int,
            val startPeriod: Int,
            val numPeriods: Int,
            val startTime: String,
            val endTime: String,
            val room: String,
            val lecturerEntries: List<LecturerEntry>,
            val credits: String,
        )

        val rawSessions = mutableListOf<RawSession>()
        val seenPairs = mutableListOf<Pair<String, String>>()

        for (i in 0 until arr.length()) {
            val subj = arr.optJSONObject(i) ?: continue
            val code = subj.optString("ma_hp", "N/A")
            val name = subj.optString("ten_hp", "Môn học")
            val group = subj.optString("nhom_to", subj.optString("nhom", ""))
            val subjCredits = subj.optString("so_tc", subj.optString("so_tin_chi", "")).takeIf { it.isNotBlank() && it != "null" }.orEmpty()
            val subjGvList = extractLecturerEntries(subj)
            val details = subj.optJSONArray("chi_tiet_tkb") ?: continue
            for (j in 0 until details.length()) {
                val d = details.optJSONObject(j) ?: continue
                val dateStr = d.optString("ngay_hoc", "")
                if (dateStr.isBlank()) continue
                val thu = d.optInt("thu", 2)
                val startP = d.optInt("tiet_bd", 1)
                val numP = d.optInt("so_tiet", 3)
                val detailGvList = extractLecturerEntries(d).ifEmpty { subjGvList }
                detailGvList.forEach { entry ->
                    val idKey = entry.staffCode.ifBlank { entry.birthYear2.orEmpty() }
                    if (idKey.isNotBlank()) {
                        seenPairs.add(normalizePersonName(entry.name) to idKey)
                    }
                }
                val credits = d.optString("so_tc", d.optString("so_tin_chi", "")).takeIf { it.isNotBlank() && it != "null" } ?: subjCredits
                val apiStart = d.optString("gio_bd", "").takeIf { it.isNotBlank() && it != "null" }?.let { normalizeTimeHhMm(it) }
                val apiEnd = d.optString("gio_kt", "").takeIf { it.isNotBlank() && it != "null" }?.let { normalizeTimeHhMm(it) }
                rawSessions.add(
                    RawSession(
                        subjectCode = code,
                        subjectName = name,
                        group = group,
                        dateStr = dateStr,
                        dayOfWeek = thu,
                        startPeriod = startP,
                        numPeriods = numP,
                        startTime = apiStart ?: AcademicAnalyzer.periodToStartTime(startP),
                        endTime = apiEnd ?: AcademicAnalyzer.periodToEndTime(startP, numP),
                        room = d.optString("phong_hoc", "—").ifBlank { "—" },
                        lecturerEntries = detailGvList,
                        credits = credits,
                    ),
                )
            }
        }

        // Đối chiếu toàn bộ giảng viên đã từng gặp trên tất cả học kỳ/tài khoản -> chỉ gắn (yy) cho người trùng họ tên
        val duplicateNames = vault.recordAndGetDuplicateLecturerNames(seenPairs)
        rawSessions.map { r ->
            val formattedLecturers = r.lecturerEntries.map { entry ->
                formatLecturerWithDup(entry, duplicateNames)
            }.distinct()
            ScheduleSession(
                subjectCode = r.subjectCode,
                subjectName = r.subjectName,
                group = r.group,
                dateStr = r.dateStr,
                dayOfWeek = r.dayOfWeek,
                startPeriod = r.startPeriod,
                numPeriods = r.numPeriods,
                startTime = r.startTime,
                endTime = r.endTime,
                room = r.room,
                lecturer = formattedLecturers.joinToString(", "),
                lecturers = formattedLecturers,
                credits = r.credits,
            )
        }
    }.getOrDefault(emptyList())

    private fun extractLecturerEntries(obj: JSONObject): List<LecturerEntry> {
        val list = mutableListOf<LecturerEntry>()
        fun toEntry(item: JSONObject): LecturerEntry? {
            val n = item.optString(
                "ho_ten",
                item.optString("ten_gv", item.optString("ten_giang_vien", item.optString("name", ""))),
            ).trim()
            if (n.isBlank() || n == "null") return null

            val birthYearRaw = item.optClean("nam_sinh", "ngay_sinh")
            val yyFromBirth = if (birthYearRaw.isNotBlank()) {
                Regex("(?:19|20)(\\d{2})").find(birthYearRaw)?.groupValues?.getOrNull(1)
                    ?: Regex("^(\\d{2})$").find(birthYearRaw)?.groupValues?.getOrNull(1)
            } else null

            val staffCode = item.optClean("ma_nhan_vien", "ma_gv")
            val yyFromCode = if (staffCode.length >= 6) {
                Regex("(\\d{2})$").find(staffCode)?.groupValues?.getOrNull(1)
            } else null

            return LecturerEntry(
                name = n,
                staffCode = staffCode,
                birthYear2 = yyFromBirth ?: yyFromCode,
            )
        }

        fun parseJsonArray(a: JSONArray) {
            for (k in 0 until a.length()) {
                val item = a.opt(k)
                when (item) {
                    is JSONObject -> toEntry(item)?.let { list.add(it) }
                    is String -> if (item.isNotBlank() && item != "null") list.add(LecturerEntry(item.trim(), "", null))
                }
            }
        }
        for (arrKey in listOf("giang_vien", "danh_sach_gv", "giang_viens", "ds_gv", "ten_gv")) {
            val a = obj.optJSONArray(arrKey)
            if (a != null && a.length() > 0) {
                parseJsonArray(a)
                if (list.isNotEmpty()) break
            }
        }
        if (list.isNotEmpty()) return list.distinctBy { "${it.name.lowercase()}_${it.staffCode.uppercase()}" }

        val rawStr = obj.optString("ten_gv", obj.optString("giang_vien", obj.optString("ho_ten_gv", ""))).trim()
        if (rawStr.isBlank() || rawStr == "null") return emptyList()
        if (rawStr.startsWith("[")) {
            runCatching { parseJsonArray(JSONArray(rawStr)) }
            if (list.isNotEmpty()) return list.distinctBy { "${it.name.lowercase()}_${it.staffCode.uppercase()}" }
        }
        if (rawStr.startsWith("{")) {
            runCatching { toEntry(JSONObject(rawStr))?.let { list.add(it) } }
            if (list.isNotEmpty()) return list.distinctBy { "${it.name.lowercase()}_${it.staffCode.uppercase()}" }
        }
        return rawStr.split(",", ";", "\n", "|")
            .map { it.trim() }
            .filter { it.isNotBlank() && !it.startsWith("{") && !it.startsWith("[") }
            .distinct()
            .map { LecturerEntry(it, "", null) }
    }

    private fun normalizeTimeHhMm(raw: String): String {
        val parts = raw.trim().split(":")
        return if (parts.size >= 2) "${parts[0].padStart(2, '0')}:${parts[1].padStart(2, '0')}" else raw.trim()
    }

    private fun parseExams(raw: String): List<ExamItem> = runCatching {
        val arr = JSONArray(raw)
        val today = LocalDate.now()
        val isoFmt = DateTimeFormatter.ofPattern("yyyy-MM-dd")
        val vnFmt = DateTimeFormatter.ofPattern("dd/MM/yyyy")

        buildList {
            for (i in 0 until arr.length()) {
                val sem = arr.optJSONObject(i) ?: continue
                val semKey = sem.optString("nam_hoc_hoc_ky")
                val semName = sem.optString("nam_hoc_hoc_ky_name", semKey)
                val list = sem.optJSONArray("lich_thi") ?: continue
                for (j in 0 until list.length()) {
                    val m = list.optJSONObject(j) ?: continue
                    val iso = m.optString("ngay_thi", "")
                    val parsedDate = runCatching { LocalDate.parse(iso, isoFmt) }.getOrNull()
                    val vnDate = parsedDate?.format(vnFmt) ?: iso.ifBlank { "—" }
                    val daysUntil = parsedDate?.let { ChronoUnit.DAYS.between(today, it) }
                    val mins = m.optString("so_phut", "").let { if (it.isNotBlank() && it != "null") "$it phút" else "—" }
                    add(
                        ExamItem(
                            semesterKey = semKey,
                            semesterName = semName,
                            subjectCode = m.optString("ma_hp", "—"),
                            subjectName = m.optString("ten_hp", "—"),
                            examDate = vnDate,
                            isoDate = iso,
                            examTime = m.optString("gio_thi", "—").ifBlank { "—" },
                            room = m.optString("phong_thi", "—").ifBlank { "—" },
                            format = m.optString("hinh_thuc_thi", "—").ifBlank { "—" },
                            durationMinutes = mins,
                            daysUntil = daysUntil,
                        ),
                    )
                }
            }
        }.sortedBy { it.isoDate }
    }.getOrDefault(emptyList())

    private fun parseGrades(raw: String): List<SemesterGrades> = runCatching {
        val arr = JSONArray(raw)
        buildList {
            for (i in 0 until arr.length()) {
                val sem = arr.optJSONObject(i) ?: continue
                val key = sem.optString("nam_hoc_hoc_ky")
                val name = sem.optString("nam_hoc_hoc_ky_name", key)
                val tl = sem.optJSONObject("diem_tich_luy")
                val details = sem.optJSONArray("diem_chi_tiet")
                val courses = buildList {
                    if (details != null) {
                        for (j in 0 until details.length()) {
                            val c = details.optJSONObject(j) ?: continue
                            add(
                                CourseGrade(
                                    subjectCode = c.optString("ma_hp", "—"),
                                    subjectName = c.optString("ten_hp", "—"),
                                    credits = c.optString("stc", "0").replace(",", ".").toDoubleOrNull()?.toInt() ?: 0,
                                    kt1 = c.optString("diem_kiem_tra_1", "").takeIf { it != "null" } ?: "",
                                    kt2 = c.optString("diem_kiem_tra_2", "").takeIf { it != "null" } ?: "",
                                    finalExam = c.optString("diem_thi", "").takeIf { it != "null" } ?: "",
                                    score10 = c.optString("diem_he_10", "").replace(",", ".").toDoubleOrNull(),
                                    score4 = c.optString("diem_he_4", "").replace(",", ".").toDoubleOrNull(),
                                    letterGrade = c.optString("diem_chu", "—").takeIf { it != "null" && it.isNotBlank() } ?: "—",
                                ),
                            )
                        }
                    }
                }.sortedBy { it.subjectName }

                add(
                    SemesterGrades(
                        semesterKey = key,
                        semesterName = name,
                        semesterGpa4 = tl?.optString("diem_trung_binh_he_4")?.replace(",", ".")?.toDoubleOrNull(),
                        cumulativeGpa4 = tl?.optString("diem_trung_binh_tich_luy_he_4")?.replace(",", ".")?.toDoubleOrNull(),
                        earnedCredits = tl?.optString("so_tin_chi_dat")?.replace(",", ".")?.toDoubleOrNull()?.toInt() ?: 0,
                        cumulativeCredits = tl?.optString("so_tin_chi_tich_luy")?.replace(",", ".")?.toDoubleOrNull()?.toInt() ?: 0,
                        courses = courses,
                    ),
                )
            }
        }.sortedByDescending { it.semesterKey }
    }.getOrDefault(emptyList())

    private fun parseSemesters(raw: String): List<SemesterOption> = runCatching {
        val arr = JSONArray(raw)
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val code = o.optString("ma_hoc_ky")
                val name = o.optString("ten_hoc_ky", code)
                if (code.isNotBlank()) add(SemesterOption(code, name))
            }
        }.sortedByDescending { it.code }
    }.getOrDefault(emptyList())

    private fun JSONObject.optClean(vararg keys: String, fallback: String = ""): String {
        for (k in keys) {
            if (!isNull(k)) {
                val v = optString(k, "").trim()
                if (v.isNotBlank() && v != "null") return v
            }
        }
        return fallback
    }

    private fun parseCourseSections(raw: String, semesterCode: String): List<CourseSection> = runCatching {
        val arr = JSONArray(raw)
        val rawItems = mutableListOf<Triple<JSONObject, JSONObject, List<LecturerEntry>>>()
        val seenPairs = mutableListOf<Pair<String, String>>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val info = o.optJSONObject("json_thong_tin") ?: JSONObject()
            val gvList = extractLecturerEntries(info).ifEmpty { extractLecturerEntries(o) }
            gvList.forEach { entry ->
                val idKey = entry.staffCode.ifBlank { entry.birthYear2.orEmpty() }
                if (idKey.isNotBlank()) seenPairs.add(normalizePersonName(entry.name) to idKey)
            }
            rawItems.add(Triple(o, info, gvList))
        }
        val duplicateNames = vault.recordAndGetDuplicateLecturerNames(seenPairs)
        rawItems.map { (o, info, gvList) ->
            val keyCheck = o.optClean("key_check", "key_lop_hoc_phan")
            val gvText = gvList.map { formatLecturerWithDup(it, duplicateNames) }.distinct().joinToString(", ")
                .ifBlank { info.optClean("ten_giang_vien", fallback = "—") }
            CourseSection(
                keyCheck = keyCheck,
                semesterCode = semesterCode,
                subjectCode = info.optClean("ma_mon_hoc", fallback = "—"),
                subjectName = info.optClean("ten_mon_hoc", fallback = "Học phần"),
                group = info.optClean("nhom_to"),
                credits = info.optClean("so_tin_chi", fallback = "—"),
                lecturer = gvText,
                room = info.optClean("phong_hoc", fallback = "—"),
                scheduleText = info.optClean("thoi_gian_hoc"),
            )
        }
    }.getOrDefault(emptyList())

    private fun parseAttendanceLogs(raw: String): List<AttendanceLogItem> = runCatching {
        val root = JSONObject(raw)
        val arr = root.optJSONArray("result") ?: return emptyList()
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val lt = o.optJSONObject("lich_trinh") ?: JSONObject()
                val dd = o.optJSONObject("diem_danh") ?: JSONObject()
                val date = lt.optClean("ngay_hoc", fallback = "—")
                val bd = lt.optClean("gio_bat_dau")
                val kt = lt.optClean("gio_ket_thuc")
                val phong = lt.optClean("ma_phong", "phong_hoc")
                val timeRoom = buildList {
                    if (bd.isNotBlank() && kt.isNotBlank()) add("${normalizeTimeHhMm(bd)}–${normalizeTimeHhMm(kt)}")
                    else {
                        val tiet = lt.optClean("tiet_hoc", "ca_hoc")
                        if (tiet.isNotBlank()) add(tiet)
                    }
                    if (phong.isNotBlank()) add(phong)
                }.joinToString(" • ")

                val ketQua = dd.optClean("ket_qua").ifBlank { o.optClean("trang_thai", "status") }.lowercase()
                val isPresent = ketQua == "co_mat" || ketQua.contains("co_mat") || ketQua.contains("có mặt") || o.optBoolean("da_diem_danh", false)
                val isAbsent = ketQua == "vang_mat" || ketQua == "vang" || ketQua.contains("vang") || ketQua.contains("vắng")
                val label = when {
                    isPresent -> "Có mặt"
                    isAbsent -> "Vắng mặt"
                    else -> "Chưa điểm danh"
                }
                add(AttendanceLogItem(date, timeRoom, label, isPresent, isAbsent))
            }
        }
    }.getOrDefault(emptyList())

    private fun parseClassStudents(raw: String): List<ClassStudent> = runCatching {
        val root = JSONObject(raw)
        val memberObj = root.optJSONObject("lop")?.optJSONObject("json_member") ?: return emptyList()
        buildList {
            val keys = memberObj.keys()
            while (keys.hasNext()) {
                val mssv = keys.next()
                val info = memberObj.optJSONObject(mssv) ?: continue
                add(
                    ClassStudent(
                        mssv = mssv,
                        fullName = info.optString("ho_ten", ""),
                        classCode = info.optString("lop", ""),
                    ),
                )
            }
        }.sortedBy { it.fullName.substringAfterLast(" ") }
    }.getOrDefault(emptyList())

    companion object {
        private const val CACHE_TKB_MS = 60 * 60 * 1000L
        private const val CACHE_LONG_MS = 12 * 60 * 60 * 1000L
    }
}
