package vn.ehutech.pro.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import vn.ehutech.pro.data.local.NoteMutation
import vn.ehutech.pro.data.local.NoteRevision
import vn.ehutech.pro.data.local.CryptoVault
import vn.ehutech.pro.data.local.ReminderScheduler
import vn.ehutech.pro.data.model.ApiHealthMetrics
import vn.ehutech.pro.data.model.AttendanceLogItem
import vn.ehutech.pro.data.model.ClassStudent
import vn.ehutech.pro.data.model.CourseSection
import vn.ehutech.pro.data.model.ExamItem
import vn.ehutech.pro.data.model.GpaAnalysis
import vn.ehutech.pro.data.model.HutechCampuses
import vn.ehutech.pro.data.model.PortalNotice
import vn.ehutech.pro.data.model.ReminderSettings
import vn.ehutech.pro.data.model.SavedAccount
import vn.ehutech.pro.data.model.ScheduleSession
import vn.ehutech.pro.data.model.SemesterGrades
import vn.ehutech.pro.data.model.SemesterOption
import vn.ehutech.pro.data.repository.HutechRepository
import vn.ehutech.pro.data.repository.RepoResult
import vn.ehutech.pro.domain.AcademicAnalyzer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class AttendanceSuccessReceipt(
    val code: String,
    val message: String,
    val campusName: String,
    val timestampLabel: String,
    val matchedSection: CourseSection?,
    val fallbackSubjectName: String?,
)

enum class MainTab { HOME, SCHEDULE, ACADEMICS, UTILITIES }
enum class ScheduleSubTab { TIMETABLE, EXAMS }
enum class AcademicsSubTab { GPA, GRADES, COURSES, STUDY }
enum class UtilitiesSubTab { NOTICES, SV5T, SYSTEM }

data class AppUiState(
    val darkTheme: Boolean = false,
    val activeAccount: SavedAccount? = null,
    val accounts: List<SavedAccount> = emptyList(),
    val selectedTab: MainTab = MainTab.HOME,
    val scheduleSubTab: ScheduleSubTab = ScheduleSubTab.TIMETABLE,
    val academicsSubTab: AcademicsSubTab = AcademicsSubTab.GPA,
    val utilitiesSubTab: UtilitiesSubTab = UtilitiesSubTab.NOTICES,

    val isLoggingIn: Boolean = false,
    val loginError: String? = null,
    val showAddAccountDialog: Boolean = false,

    val isRefreshing: Boolean = false,
    val bannerMessage: String? = null,

    val schedule: List<ScheduleSession> = emptyList(),
    val weekOffset: Int = 0,
    val exams: List<ExamItem> = emptyList(),
    val grades: List<SemesterGrades> = emptyList(),
    val gpaAnalysis: GpaAnalysis? = null,

    val semesters: List<SemesterOption> = emptyList(),
    val selectedSemesterCode: String? = null,
    val courseSections: List<CourseSection> = emptyList(),
    val selectedSection: CourseSection? = null,
    val sectionAttendance: List<AttendanceLogItem> = emptyList(),
    val sectionStudents: List<ClassStudent> = emptyList(),
    val isLoadingSectionDetail: Boolean = false,

    val preferredCampus: String = HutechCampuses.ALL.first().name,
    val showAttendanceSheet: Boolean = false,
    val isSubmittingAttendance: Boolean = false,
    val attendanceFeedback: Pair<Boolean, String>? = null,
    val attendanceSuccessReceipt: AttendanceSuccessReceipt? = null,

    val showStudentIdDialog: Boolean = false,
    val inAppPortalUrl: String? = null,

    val noticeCategory: String = "daotao",
    val notices: List<PortalNotice> = emptyList(),
    val isLoadingNotices: Boolean = false,

    val sv5tEvidences: List<vn.ehutech.pro.data.model.Sv5tEvidence> = emptyList(),
    val studyNotes: List<vn.ehutech.pro.domain.StudyNote> = emptyList(),
    val studyNoteIssue: StudyNoteActionResult? = null,
    val studyNoteRevision:StudyNoteUiRevision?=null,
    val studyImportInProgress:Boolean=false,
    val studyEditor:StudyNoteEditor?=null,
    val studyEditorCount:Int=0,
    val studyEditorSaving:Boolean=false,
    val studyImportPending:Boolean=false,
    val reminderSettings: ReminderSettings = ReminderSettings(),
    val healthMetrics: ApiHealthMetrics = ApiHealthMetrics(),
    val isCheckingUpdate: Boolean = false,
    val isDownloadingUpdate: Boolean = false,
    val updateDownloadProgress: Int = 0,
    val updateInfo: vn.ehutech.pro.data.remote.AppUpdateInfo? = null,
    val showUpdateDialog: Boolean = false,
    val updateError: String? = null,
    val pendingApkFile: java.io.File? = null,
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val vault = CryptoVault(application)
    private val repo = HutechRepository(vault)
    private val notePresentation=StudyNotePresentation().apply { load(vault.loadStudyNoteSnapshot()) }
    private val noteMutex=Mutex()
    private val noteDrafts=StudyNoteDraftBook()

    private var refreshJob: Job? = null
    private var sectionsJob: Job? = null
    private var sectionDetailJob: Job? = null
    private var noticesJob: Job? = null

    private val _uiState = MutableStateFlow(
        run {
            val savedAccounts = vault.getAccounts()
            val activeUser = vault.getActiveUsername()
            val activeAcc = savedAccounts.firstOrNull { it.username == activeUser } ?: savedAccounts.firstOrNull()
            AppUiState(
                darkTheme = vault.isDarkTheme(),
                activeAccount = activeAcc,
                accounts = savedAccounts,
                preferredCampus = vault.getPreferredCampus(),
                reminderSettings = vault.getReminderSettings(),
                sv5tEvidences = vault.getSv5tEvidences(),
                studyNotes = notePresentation.notes,
                studyNoteIssue = notePresentation.issue,
                studyNoteRevision=notePresentation.revision?.let(::StudyNoteUiRevision),
            )
        },
    )
    val uiState: StateFlow<AppUiState> = _uiState.asStateFlow()

    init {
        val acc = _uiState.value.activeAccount
        if (acc != null) {
            // Nạp tức thì dữ liệu cache trên luồng nền (<30ms) trước khi đồng bộ mạng
            viewModelScope.launch {
                val (cachedTkb, cachedExams, cachedGrades) = withContext(Dispatchers.Default) {
                    Triple(
                        repo.loadCachedSchedule(acc),
                        repo.loadCachedExams(acc),
                        repo.loadCachedGrades(acc),
                    )
                }
                if (_uiState.value.activeAccount?.username == acc.username &&
                    (cachedTkb.isNotEmpty() || cachedExams.isNotEmpty() || cachedGrades.isNotEmpty())
                ) {
                    val activeCodes = cachedTkb.map { it.subjectCode.trim().uppercase() }.filter { it.isNotBlank() }.toSet()
                    val gpa = if (cachedGrades.isNotEmpty()) AcademicAnalyzer.analyzeGrades(cachedGrades, activeCodes) else null
                    _uiState.update {
                        it.copy(
                            schedule = it.schedule.ifEmpty { cachedTkb },
                            exams = it.exams.ifEmpty { cachedExams },
                            grades = it.grades.ifEmpty { cachedGrades },
                            gpaAnalysis = it.gpaAnalysis ?: gpa,
                        )
                    }
                }
                refreshAllData(force = false)
            }
        }
        pingApi()
        autoCheckGitHubUpdate()
    }

    fun toggleTheme() {
        val next = !_uiState.value.darkTheme
        vault.setDarkTheme(next)
        _uiState.update { it.copy(darkTheme = next) }
    }

    fun selectTab(tab: MainTab) {
        _uiState.update { it.copy(selectedTab = tab) }
        if (tab == MainTab.ACADEMICS && _uiState.value.academicsSubTab == AcademicsSubTab.STUDY) refreshStudyNotes()
        if (tab == MainTab.UTILITIES && _uiState.value.notices.isEmpty() && !_uiState.value.isLoadingNotices) {
            loadNotices(_uiState.value.noticeCategory, force = false)
        }
    }

    fun openSchedule(subTab: ScheduleSubTab) {
        _uiState.update { it.copy(selectedTab = MainTab.SCHEDULE, scheduleSubTab = subTab) }
    }

    fun openAcademics(subTab: AcademicsSubTab) {
        _uiState.update { it.copy(selectedTab = MainTab.ACADEMICS, academicsSubTab = subTab) }
        if(subTab == AcademicsSubTab.STUDY) refreshStudyNotes()
    }

    fun openUtilities(subTab: UtilitiesSubTab) {
        _uiState.update { it.copy(selectedTab = MainTab.UTILITIES, utilitiesSubTab = subTab) }
    }

    fun setWeekOffset(offset: Int) {
        _uiState.update { it.copy(weekOffset = offset) }
    }

    fun openAttendanceSheet(open: Boolean) {
        _uiState.update { it.copy(showAttendanceSheet = open, attendanceFeedback = if (open) null else it.attendanceFeedback) }
    }

    fun openStudentIdDialog(open: Boolean) {
        _uiState.update { it.copy(showStudentIdDialog = open) }
    }

    fun openInAppPortal(url: String?) {
        _uiState.update { it.copy(inAppPortalUrl = url) }
    }

    fun openAddAccountDialog(open: Boolean) {
        _uiState.update { it.copy(showAddAccountDialog = open, loginError = null) }
    }

    fun clearBanner() {
        _uiState.update { it.copy(bannerMessage = null) }
    }

    fun login(username: String, password: String) {
        if (_uiState.value.isLoggingIn) return
        val prevUser = _uiState.value.activeAccount?.username
        viewModelScope.launch {
            _uiState.update { it.copy(isLoggingIn = true, loginError = null) }
            when (val res = repo.login(username.trim(), password)) {
                is RepoResult.Success -> {
                    if (prevUser != null && prevUser != res.data.username) {
                        vn.ehutech.pro.ui.screens.clearPortalSession()
                    }
                    cancelDataJobs()
                    _uiState.update {
                        it.copy(
                            isLoggingIn = false,
                            activeAccount = res.data,
                            accounts = vault.getAccounts(),
                            showAddAccountDialog = false,
                            selectedTab = MainTab.HOME,
                            schedule = emptyList(),
                            exams = emptyList(),
                            grades = emptyList(),
                            gpaAnalysis = null,
                            semesters = emptyList(),
                            selectedSemesterCode = null,
                            courseSections = emptyList(),
                            selectedSection = null,
                            bannerMessage = "Đăng nhập thành công: ${res.data.fullName}",
                        )
                    }
                    refreshAllData(force = true)
                }
                is RepoResult.Error -> {
                    _uiState.update { it.copy(isLoggingIn = false, loginError = res.message) }
                }
            }
        }
    }

    private fun cancelDataJobs() {
        refreshJob?.cancel()
        sectionsJob?.cancel()
        sectionDetailJob?.cancel()
    }

    fun switchAccount(username: String) {
        if (_uiState.value.activeAccount?.username == username) return
        cancelDataJobs()
        vn.ehutech.pro.ui.screens.clearPortalSession()
        vault.setActiveUsername(username)
        val active = vault.getActiveAccount()
        _uiState.update {
            it.copy(
                activeAccount = active,
                accounts = vault.getAccounts(),
                schedule = emptyList(),
                exams = emptyList(),
                grades = emptyList(),
                gpaAnalysis = null,
                semesters = emptyList(),
                selectedSemesterCode = null,
                courseSections = emptyList(),
                selectedSection = null,
                bannerMessage = active?.let { a -> "Đã chuyển sang ${a.fullName} (${a.username})" },
            )
        }
        refreshAllData(force = false)
    }

    fun logoutAccount(username: String) {
        cancelDataJobs()
        vn.ehutech.pro.ui.screens.clearPortalSession()
        val removedOk = runCatching { vault.removeAccount(username) }.isSuccess
        if (!removedOk) {
            _uiState.update {
                it.copy(bannerMessage = "Không thể cập nhật kho mã hóa tài khoản. Vui lòng thử lại.")
            }
            return
        }
        val active = vault.getActiveAccount()
        _uiState.update {
            it.copy(
                activeAccount = active,
                accounts = vault.getAccounts(),
                schedule = emptyList(),
                exams = emptyList(),
                grades = emptyList(),
                gpaAnalysis = null,
                semesters = emptyList(),
                selectedSemesterCode = null,
                courseSections = emptyList(),
                selectedSection = null,
            )
        }
        if (active != null) {
            refreshAllData(force = false)
        } else {
            ReminderScheduler.cancelAll(getApplication())
            vn.ehutech.pro.widget.EhutechWidgetUpdater.refreshAll(getApplication())
        }
    }

    fun refreshAllData(force: Boolean = true) {
        val account = _uiState.value.activeAccount ?: return
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            _uiState.update { it.copy(isRefreshing = true) }
            val tkbDef = async { repo.fetchSchedule(account, force) }
            val examDef = async { repo.fetchExams(account, force) }
            val gradeDef = async { repo.fetchGrades(account, force) }
            val semDef = async { repo.fetchSemesters(account) }

            val tkbRes = tkbDef.await()
            val examRes = examDef.await()
            val gradeRes = gradeDef.await()
            val semRes = semDef.await()

            if (_uiState.value.activeAccount?.username != account.username) return@launch

            val scheduleList = (tkbRes as? RepoResult.Success)?.data ?: _uiState.value.schedule
            val examList = (examRes as? RepoResult.Success)?.data ?: _uiState.value.exams
            val gradeList = (gradeRes as? RepoResult.Success)?.data ?: _uiState.value.grades
            val semList = (semRes as? RepoResult.Success)?.data ?: _uiState.value.semesters
            val activeSubjectCodes = scheduleList.map { it.subjectCode.trim().uppercase() }.filter { it.isNotBlank() }.toSet()
            val gpa = if (gradeList.isNotEmpty()) AcademicAnalyzer.analyzeGrades(gradeList, activeSubjectCodes) else null

            val firstSem = _uiState.value.selectedSemesterCode ?: semList.firstOrNull()?.code
            _uiState.update {
                it.copy(
                    isRefreshing = false,
                    schedule = scheduleList,
                    exams = examList,
                    grades = gradeList,
                    gpaAnalysis = gpa,
                    semesters = semList,
                    selectedSemesterCode = firstSem,
                    healthMetrics = repo.apiClient.currentMetrics(),
                )
            }

            if (firstSem != null) {
                loadCourseSections(firstSem)
            }
            ReminderScheduler.scheduleAll(getApplication(), _uiState.value.reminderSettings, scheduleList, examList)
            vn.ehutech.pro.widget.EhutechWidgetUpdater.refreshAll(getApplication())
        }
    }

    fun loadCourseSections(semesterCode: String) {
        val account = _uiState.value.activeAccount ?: return
        sectionsJob?.cancel()
        sectionsJob = viewModelScope.launch {
            _uiState.update { it.copy(selectedSemesterCode = semesterCode, selectedSection = null) }
            when (val res = repo.fetchCourseSections(account, semesterCode)) {
                is RepoResult.Success -> {
                    if (_uiState.value.activeAccount?.username != account.username) return@launch
                    _uiState.update { it.copy(courseSections = res.data) }
                    if (!account.isDemo && res.data.isNotEmpty()) {
                        val enriched = repo.enrichAccountFromClassRoster(account, res.data)
                        if (_uiState.value.activeAccount?.username == account.username && enriched != account) {
                            _uiState.update {
                                it.copy(
                                    activeAccount = enriched,
                                    accounts = vault.getAccounts(),
                                )
                            }
                        }
                    }
                }
                is RepoResult.Error -> {
                    if (_uiState.value.activeAccount?.username == account.username) {
                        _uiState.update { it.copy(bannerMessage = res.message) }
                    }
                }
            }
        }
    }

    fun selectCourseSection(section: CourseSection?) {
        sectionDetailJob?.cancel()
        _uiState.update { it.copy(selectedSection = section, sectionAttendance = emptyList(), sectionStudents = emptyList(), isLoadingSectionDetail = false) }
        if (section == null) return
        val account = _uiState.value.activeAccount ?: return
        sectionDetailJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingSectionDetail = true) }
            val attDef = async { repo.fetchCourseAttendance(account, section.keyCheck) }
            val stuDef = async { repo.fetchCourseStudents(account, section.keyCheck) }
            val att = (attDef.await() as? RepoResult.Success)?.data ?: emptyList()
            val stu = (stuDef.await() as? RepoResult.Success)?.data ?: emptyList()
            if (_uiState.value.activeAccount?.username != account.username || _uiState.value.selectedSection?.keyCheck != section.keyCheck) return@launch
            _uiState.update {
                it.copy(
                    isLoadingSectionDetail = false,
                    sectionAttendance = att,
                    sectionStudents = stu,
                )
            }
        }
    }

    fun setPreferredCampus(campusName: String) {
        vault.setPreferredCampus(campusName)
        _uiState.update { it.copy(preferredCampus = campusName) }
    }

    fun submitAttendance(code: String) {
        val account = _uiState.value.activeAccount ?: return
        val campus = HutechCampuses.findByName(_uiState.value.preferredCampus)
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmittingAttendance = true, attendanceFeedback = null) }
            when (val res = repo.submitAttendance(account, code, campus)) {
                is RepoResult.Success -> {
                    val currentState = _uiState.value
                    var sections = currentState.courseSections
                    if (sections.isEmpty()) {
                        val semCode = currentState.selectedSemesterCode
                            ?: currentState.semesters.firstOrNull()?.code
                        if (semCode != null) {
                            val fetched = (repo.fetchCourseSections(account, semCode) as? RepoResult.Success)?.data
                            if (!fetched.isNullOrEmpty()) {
                                sections = fetched
                                _uiState.update { it.copy(courseSections = fetched, selectedSemesterCode = semCode) }
                            }
                        }
                    }
                    val outcome = res.data
                    val (matchedSection, fallbackSubject) = resolveAttendedSection(
                        outcome = outcome,
                        schedule = _uiState.value.schedule,
                        sections = sections,
                    )
                    val stamp = SimpleDateFormat("HH:mm • dd/MM/yyyy", Locale.getDefault()).format(Date())
                    val receipt = AttendanceSuccessReceipt(
                        code = code.trim(),
                        message = outcome.message,
                        campusName = campus.shortName,
                        timestampLabel = stamp,
                        matchedSection = matchedSection,
                        fallbackSubjectName = fallbackSubject,
                    )
                    _uiState.update {
                        it.copy(
                            isSubmittingAttendance = false,
                            showAttendanceSheet = false,
                            attendanceFeedback = true to outcome.message,
                            attendanceSuccessReceipt = receipt,
                        )
                    }
                }
                is RepoResult.Error -> _uiState.update {
                    it.copy(
                        isSubmittingAttendance = false,
                        attendanceFeedback = false to res.message,
                        bannerMessage = if (!it.showAttendanceSheet) res.message else it.bannerMessage,
                    )
                }
            }
        }
    }

    fun completeAttendanceSuccessAndOpenSubject() {
        val receipt = _uiState.value.attendanceSuccessReceipt
        val targetSection = receipt?.matchedSection
        _uiState.update {
            it.copy(
                attendanceSuccessReceipt = null,
                selectedTab = MainTab.ACADEMICS,
                academicsSubTab = AcademicsSubTab.COURSES,
            )
        }
        if (targetSection != null) {
            selectCourseSection(targetSection)
        }
    }

    private fun resolveAttendedSection(
        outcome: HutechRepository.AttendanceSubmitOutcome,
        schedule: List<ScheduleSession>,
        sections: List<CourseSection>,
    ): Pair<CourseSection?, String?> {
        // 1. Ưu tiên tuyệt đối metadata trả về trực tiếp từ API điểm danh (nếu có)
        if (outcome.keyCheckHint.isNotBlank()) {
            val byKey = sections.firstOrNull { it.keyCheck.equals(outcome.keyCheckHint, ignoreCase = true) }
            if (byKey != null) return byKey to byKey.subjectName
        }
        if (outcome.subjectCodeHint.isNotBlank()) {
            val byCode = sections.firstOrNull { it.subjectCode.trim().equals(outcome.subjectCodeHint, ignoreCase = true) }
            if (byCode != null) return byCode to byCode.subjectName
        }
        if (outcome.subjectNameHint.isNotBlank()) {
            val hintLower = outcome.subjectNameHint.lowercase(Locale.getDefault())
            val byName = sections.firstOrNull { it.subjectName.trim().lowercase(Locale.getDefault()) == hintLower }
                ?: sections.firstOrNull { it.subjectName.trim().lowercase(Locale.getDefault()).contains(hintLower) }
            if (byName != null) return byName to byName.subjectName
            return null to outcome.subjectNameHint
        }

        val normalizedMsg = outcome.message.trim().lowercase(Locale.getDefault())
        if (normalizedMsg.isNotBlank() && sections.isNotEmpty()) {
            val byMsg = sections.firstOrNull { sec ->
                val code = sec.subjectCode.trim().lowercase(Locale.getDefault())
                val name = sec.subjectName.trim().lowercase(Locale.getDefault())
                (code.length >= 4 && normalizedMsg.contains(code)) ||
                    (name.length >= 4 && normalizedMsg.contains(name))
            }
            if (byMsg != null) return byMsg to byMsg.subjectName
        }

        // 2. Khớp theo tiết học đang diễn ra (hoặc sát giờ trong ±60 phút)
        val now = Date()
        val todayStr = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(now)
        val nowHm = SimpleDateFormat("HH:mm", Locale.getDefault()).format(now)
        val nowMinutes = parseHmToMinutes(nowHm) ?: 0
        val todaySessions = schedule
            .filter { it.dateStr.trim() == todayStr }
            .sortedWith(compareBy<ScheduleSession>({ it.startPeriod }, { it.startTime }))

        val activeSession = todaySessions.firstOrNull { s ->
            val start = parseHmToMinutes(s.startTime) ?: return@firstOrNull false
            val end = parseHmToMinutes(s.endTime) ?: (start + 90)
            nowMinutes in (start - 30)..(end + 30)
        } ?: todaySessions
            .mapNotNull { s ->
                val start = parseHmToMinutes(s.startTime) ?: return@mapNotNull null
                val end = parseHmToMinutes(s.endTime) ?: (start + 90)
                val dist = when {
                    nowMinutes < start -> start - nowMinutes
                    nowMinutes > end -> nowMinutes - end
                    else -> 0
                }
                if (dist <= 60) s to dist else null
            }
            .minByOrNull { it.second }
            ?.first

        if (activeSession != null) {
            val codeUpper = activeSession.subjectCode.trim().uppercase(Locale.getDefault())
            val groupNorm = activeSession.group.trim().uppercase(Locale.getDefault())
            val nameLower = activeSession.subjectName.trim().lowercase(Locale.getDefault())
            // Ưu tiên khớp cả mã môn + nhóm/tổ (phân biệt Lý thuyết vs Thực hành)
            val matched = sections.firstOrNull { sec ->
                codeUpper.isNotBlank() &&
                    sec.subjectCode.trim().equals(codeUpper, ignoreCase = true) &&
                    groupNorm.isNotBlank() &&
                    sec.group.trim().equals(groupNorm, ignoreCase = true)
            } ?: sections.firstOrNull { sec ->
                (codeUpper.isNotBlank() && sec.subjectCode.trim().equals(codeUpper, ignoreCase = true)) ||
                    (nameLower.isNotBlank() && sec.subjectName.trim().lowercase(Locale.getDefault()) == nameLower)
            } ?: sections.firstOrNull { sec ->
                nameLower.isNotBlank() && sec.subjectName.trim().lowercase(Locale.getDefault()).contains(nameLower)
            }
            return matched to activeSession.subjectName
        }

        return null to null
    }

    private fun parseHmToMinutes(hm: String): Int? {
        val parts = hm.trim().split(":")
        if (parts.size < 2) return null
        val h = parts[0].toIntOrNull() ?: return null
        val m = parts[1].toIntOrNull() ?: return null
        return h * 60 + m
    }

    fun loadNotices(categoryKey: String, force: Boolean = false) {
        noticesJob?.cancel()
        noticesJob = viewModelScope.launch {
            _uiState.update { it.copy(noticeCategory = categoryKey, isLoadingNotices = true) }
            val acc = _uiState.value.activeAccount
            val mssv = acc?.username.orEmpty()
            val classCode = acc?.classCode.orEmpty()
            val custom = if (categoryKey == "faculty" && mssv.isNotBlank()) {
                vn.ehutech.pro.data.remote.HutechPortalClient.facultySourceFor(mssv, classCode)
            } else {
                null
            }
            val items = repo.fetchPortalNotices(categoryKey, force, custom)
            if (_uiState.value.noticeCategory != categoryKey) return@launch
            _uiState.update { it.copy(notices = items, isLoadingNotices = false) }
        }
    }

    fun updateReminderSettings(settings: ReminderSettings) {
        vault.saveReminderSettings(settings)
        _uiState.update { it.copy(reminderSettings = settings) }
        ReminderScheduler.scheduleAll(getApplication(), settings, _uiState.value.schedule, _uiState.value.exams)
    }

    fun addSv5tEvidence(criterion: String, title: String, eventDate: String = "", photoPath: String = "") {
        val cleanTitle = title.trim()
        if (cleanTitle.isBlank()) return
        val dateStr = eventDate.trim().ifBlank {
            java.time.LocalDate.now().format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy"))
        }
        val ev = vn.ehutech.pro.data.model.Sv5tEvidence(
            id = java.util.UUID.randomUUID().toString(),
            criterion = criterion,
            title = cleanTitle,
            eventDate = dateStr,
            photoPath = photoPath,
        )
        vault.addSv5tEvidence(ev)
        _uiState.update { it.copy(sv5tEvidences = vault.getSv5tEvidences()) }
    }

    fun removeSv5tEvidence(id: String) {
        vault.removeSv5tEvidence(id)
        _uiState.update { it.copy(sv5tEvidences = vault.getSv5tEvidences()) }
    }

    private fun publishStudyNotes(result:StudyNoteActionResult?=notePresentation.issue) {
        _uiState.update { it.copy(studyNotes=notePresentation.notes,studyNoteIssue=notePresentation.issue,
            studyNoteRevision=notePresentation.revision?.let(::StudyNoteUiRevision),
            bannerMessage=result?.message?:it.bannerMessage) }
    }

    private fun refreshStudyNotes() {
        viewModelScope.launch {
            noteMutex.withLock {
                val loaded=withContext(Dispatchers.IO){vault.loadStudyNoteSnapshot()}
                notePresentation.load(loaded)
                publishStudyNotes()
            }
        }
    }

    private fun publishStudyDrafts(message:String?=null) {
        _uiState.update { state -> state.copy(studyEditor=noteDrafts.active,studyEditorCount=noteDrafts.count,
            studyEditorSaving=noteDrafts.activeSaving,studyImportInProgress=noteDrafts.importing,
            studyImportPending=noteDrafts.hasImported,bannerMessage=message?:state.bannerMessage) }
    }

    fun openStudyEditor(){noteDrafts.open();publishStudyDrafts()}
    fun editStudySubject(id:Long,text:String){if(noteDrafts.edit(id,subject=text))publishStudyDrafts()}
    fun editStudyContent(id:Long,text:String){if(noteDrafts.edit(id,content=text))publishStudyDrafts()}
    fun nextStudyEditor(){if(noteDrafts.next())publishStudyDrafts()}

    private suspend fun mutateStudyNote(expected:NoteRevision?,action:(NoteRevision)->NoteMutation):StudyNoteActionResult =
        noteMutex.withLock {
            // The exact displayed revision travels with the intent. No automatic retry.
            val mutation=if(expected==null)NoteMutation.Unreadable else withContext(Dispatchers.IO){action(expected)}
            val result=notePresentation.result(mutation)
            publishStudyNotes(result)
            result
        }

    // UI actions reserve the exact immutable editor first, then continue in VM scope
    // even if the composition or Activity is recreated. Edits create another version.
    fun submitStudyEditor(editor:StudyNoteEditor,displayed:StudyNoteUiRevision?) {
        if(!noteDrafts.beginSubmit(editor)){
            publishStudyDrafts("Bản nháp đã thay đổi hoặc đang lưu. Hãy thử lại sau.");return
        }
        publishStudyDrafts()
        viewModelScope.launch {
            var result=StudyNoteActionResult.WRITE_FAILED
            try {
                result=mutateStudyNote(displayed?.core){
                    vault.upsertStudyNote(it,editor.draft.subject,editor.draft.content,
                        java.util.UUID.randomUUID().toString(),System.currentTimeMillis())
                }
            } catch(cancelled:kotlinx.coroutines.CancellationException){throw cancelled}
            catch(ignored:Exception){notePresentation.result(NoteMutation.WriteFailed);publishStudyNotes(result)}
            finally {
                val cleared=noteDrafts.finish(editor,result)
                publishStudyDrafts(if(editor.imported&&result==StudyNoteActionResult.SAVED)
                    if(cleared)"Đã nạp tài liệu." else "Đã lưu phiên bản nạp; bản nháp đã sửa vẫn giữ."
                    else null)
            }
        }
    }

    // Existing portal autosave is not an editor and never clears a manual/import draft.
    suspend fun autoSaveStudyNote(subject:String,content:String):StudyNoteActionResult {
        val displayed=_uiState.value.studyNoteRevision
        return viewModelScope.async {
            mutateStudyNote(displayed?.core){
                vault.upsertStudyNote(it,subject,content,java.util.UUID.randomUUID().toString(),System.currentTimeMillis())
            }
        }.await()
    }

    // The reservation begins before the picker opens, persists through Activity
    // recreation in this VM, and occupies a slot until parsed text is handed to the book.
    fun reserveStudyFile(displayed:StudyNoteUiRevision?):StudyFileReservation? =
        noteDrafts.reserve(displayed).also {
            publishStudyDrafts(if(it==null)"Còn tài liệu đang nạp hoặc bản nháp chưa lưu. Hoàn tất trước khi nạp tệp khác." else null)
        }
    fun cancelStudyFile(reservation:StudyFileReservation) {
        if(noteDrafts.cancel(reservation))publishStudyDrafts()
    }
    fun receiveStudyFile(uri:android.net.Uri?) {
        val reservation=noteDrafts.beginParse()?:return
        if(uri==null){cancelStudyFile(reservation);return}
        viewModelScope.launch {
            try {
                val parsed=withContext(Dispatchers.IO){
                    val resolver=getApplication<Application>().contentResolver
                    val text=resolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { reader ->
                        val buf=CharArray(2048);val body=StringBuilder()
                        while(true){
                            val n=reader.read(buf)
                            if(n<0)break
                            if(n==0)throw java.io.IOException("document read stalled")
                            if(body.length+n>40_000)throw java.io.IOException("document too large")
                            body.append(buf,0,n)
                        }
                        body.toString()
                    }?:throw java.io.IOException("document unavailable")
                    StudyNoteDraft(uri.lastPathSegment?.substringAfterLast("/")?.substringBeforeLast(".")?:"Tài liệu ôn tập",text)
                }
                val editor=noteDrafts.parsed(reservation,parsed)
                publishStudyDrafts(if(editor==null)"Không có nội dung văn bản để nạp." else null)
                if(editor!=null)submitStudyEditor(editor,reservation.displayed)
            } catch(cancelled:kotlinx.coroutines.CancellationException){throw cancelled}
            catch(ignored:Exception){publishStudyDrafts("Không đọc được tệp văn bản hoặc tệp vượt 40.000 ký tự.")}
            finally {cancelStudyFile(reservation)}
        }
    }

    suspend fun removeStudyNote(id:String,displayed:StudyNoteUiRevision?):StudyNoteActionResult =
        viewModelScope.async { mutateStudyNote(displayed?.core){vault.removeStudyNote(it,id)} }.await()

    /** Ping ngầm dưới nền; nếu mạng yếu/gián đoạn tự động quét lại ngầm tối đa 3 lần. */
    fun pingApi() {
        viewModelScope.launch {
            for (attempt in 1..3) {
                val metrics = repo.pingApi()
                _uiState.update { it.copy(healthMetrics = metrics) }
                if (metrics.reachable && metrics.latencyMs < 1500L) break
                kotlinx.coroutines.delay(2500L * attempt)
            }
        }
    }

    fun downloadAndInstallUpdate() {
        if (_uiState.value.isDownloadingUpdate) return
        val info = _uiState.value.updateInfo ?: return
        val url = info.downloadUrl
        if (url.isNullOrBlank()) {
            _uiState.update { it.copy(updateError = "Bản phát hành chưa đính kèm tệp APK.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isDownloadingUpdate = true, updateDownloadProgress = 0, updateError = null) }
            val res = vn.ehutech.pro.data.remote.GitHubUpdateChecker.downloadApk(
                context = getApplication(),
                downloadUrl = url,
                onProgress = { pct -> _uiState.update { it.copy(updateDownloadProgress = pct) } },
            )
            res.onSuccess { file ->
                _uiState.update { it.copy(isDownloadingUpdate = false, updateDownloadProgress = 100, pendingApkFile = file) }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isDownloadingUpdate = false,
                        updateError = err.message ?: "Tải bản cập nhật thất bại.",
                    )
                }
            }
        }
    }

    fun consumePendingApkFile() {
        _uiState.update { it.copy(pendingApkFile = null) }
    }

    fun dismissUpdateDialog() {
        val latest = _uiState.value.updateInfo?.latestVersion
        if (!latest.isNullOrBlank()) {
            getApplication<Application>()
                .getSharedPreferences("ehutech_update_prefs", android.content.Context.MODE_PRIVATE)
                .edit()
                .putString("dismissed_version", latest)
                .apply()
        }
        _uiState.update { it.copy(showUpdateDialog = false) }
    }

    private fun autoCheckGitHubUpdate() {
        val prefs = getApplication<Application>()
            .getSharedPreferences("ehutech_update_prefs", android.content.Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val lastCheck = prefs.getLong("last_auto_check_ms", 0L)
        if (now - lastCheck < 6L * 60L * 60L * 1000L) return
        prefs.edit().putLong("last_auto_check_ms", now).apply()
        checkGitHubUpdate(silent = true)
    }

    fun checkGitHubUpdate(silent: Boolean = false) {
        viewModelScope.launch {
            if (!silent) {
                _uiState.update { it.copy(isCheckingUpdate = true, updateError = null) }
            }
            val res = vn.ehutech.pro.data.remote.GitHubUpdateChecker.checkLatest()
            res.onSuccess { info ->
                val prefs = getApplication<Application>()
                    .getSharedPreferences("ehutech_update_prefs", android.content.Context.MODE_PRIVATE)
                val dismissedVer = prefs.getString("dismissed_version", null)
                val shouldShowDialog = info.hasUpdate && (!silent || dismissedVer != info.latestVersion)
                _uiState.update {
                    it.copy(
                        isCheckingUpdate = false,
                        updateInfo = info,
                        showUpdateDialog = shouldShowDialog || it.showUpdateDialog,
                        bannerMessage = if (!silent) {
                            if (info.hasUpdate) "Có bản mới v${info.latestVersion} trên GitHub!" else "Bạn đang dùng bản mới nhất (v${info.currentVersion})."
                        } else {
                            it.bannerMessage
                        },
                    )
                }
            }.onFailure { err ->
                if (!silent) {
                    _uiState.update {
                        it.copy(isCheckingUpdate = false, updateError = err.message ?: "Không kiểm tra được cập nhật.")
                    }
                }
            }
        }
    }

    fun buildIcsContent(): String = AcademicAnalyzer.generateIcs(_uiState.value.schedule)

    fun buildGradesCsvContent(): String = AcademicAnalyzer.generateGradesCsv(_uiState.value.grades)
}
