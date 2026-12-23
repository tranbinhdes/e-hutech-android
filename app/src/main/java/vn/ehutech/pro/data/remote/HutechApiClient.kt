package vn.ehutech.pro.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import vn.ehutech.pro.data.model.ApiHealthMetrics
import vn.ehutech.pro.data.model.CampusLocation
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.atomic.AtomicInteger

data class ApiRawResponse(
    val ok: Boolean,
    val statusCode: Int,
    val body: String,
    val errorMessage: String = "",
)

/**
 * HTTP Client tập trung cho `https://api.hutech.edu.vn` kế thừa đầy đủ kiến trúc e-HUTECH v2:
 * - Exponential backoff retry cho lỗi mạng & 5xx/429
 * - Circuit Breaker (5 lỗi liên tiếp -> OPEN 30 giây -> HALF-OPEN)
 * - Auto Re-Auth khi gặp 401/403
 * - Telemetry độ trễ & trạng thái API
 */
class HutechApiClient(
    private val failureThreshold: Int = 5,
    private val recoveryTimeoutMs: Long = 30_000L,
) {
    private val circuitLock = Any()
    @Volatile private var consecutiveFailures = 0
    @Volatile private var openedAtMs: Long? = null
    @Volatile private var lastLatencyMs: Long = 0L
    @Volatile private var lastStatusCode: Int = 200
    @Volatile private var lastReachable: Boolean = true

    private val totalRequests = AtomicInteger(0)
    private val failedRequests = AtomicInteger(0)
    private val reauthCount = AtomicInteger(0)

    fun circuitState(): String = synchronized(circuitLock) {
        val opened = openedAtMs ?: return "CLOSED"
        return if (System.currentTimeMillis() - opened >= recoveryTimeoutMs) "HALF-OPEN" else "OPEN"
    }

    private fun checkCircuit(): String? = synchronized(circuitLock) {
        val opened = openedAtMs ?: return null
        val elapsed = System.currentTimeMillis() - opened
        if (elapsed < recoveryTimeoutMs) {
            val remainingSec = ((recoveryTimeoutMs - elapsed) / 1000L) + 1L
            return "Hệ thống HUTECH API đang tạm gián đoạn. Vui lòng thử lại sau $remainingSec giây."
        }
        return null
    }

    private fun recordSuccess() = synchronized(circuitLock) {
        consecutiveFailures = 0
        openedAtMs = null
        lastReachable = true
    }

    private fun recordFailure() = synchronized(circuitLock) {
        consecutiveFailures++
        lastReachable = false
        if (consecutiveFailures >= failureThreshold) {
            openedAtMs = System.currentTimeMillis()
        }
    }

    suspend fun login(username: String, password: String, deviceUuid: String): ApiRawResponse {
        val payload = JSONObject()
            .put("diuu", deviceUuid)
            .put("username", username)
            .put("password", password)
        return request(
            method = "POST",
            endpoint = LOGIN_ENDPOINT,
            payload = payload.toString(),
            token = null,
            mobileHeaders = false,
            maxRetries = 1,
        )
    }

    suspend fun getTimetable(token: String, onReauth: (suspend () -> String?)? = null): ApiRawResponse =
        requestAuthenticated("POST", TKB_ENDPOINT, "{}", token, mobileHeaders = true, onReauth = onReauth)

    suspend fun getExams(token: String, onReauth: (suspend () -> String?)? = null): ApiRawResponse =
        requestAuthenticated("POST", LICHTHI_ENDPOINT, "{}", token, mobileHeaders = true, onReauth = onReauth)

    suspend fun getGrades(token: String, onReauth: (suspend () -> String?)? = null): ApiRawResponse =
        requestAuthenticated("POST", DIEM_ENDPOINT, "{}", token, mobileHeaders = true, onReauth = onReauth)

    suspend fun getSemesters(token: String, onReauth: (suspend () -> String?)? = null): ApiRawResponse =
        requestAuthenticated("GET", HOC_PHAN_SEMESTERS_ENDPOINT, null, token, mobileHeaders = true, onReauth = onReauth)

    suspend fun searchCourseSections(
        token: String,
        semesterCodes: List<String>,
        onReauth: (suspend () -> String?)? = null,
    ): ApiRawResponse {
        val body = JSONObject().put("nam_hoc_hoc_ky", JSONArray(semesterCodes))
        return requestAuthenticated("POST", HOC_PHAN_SEARCH_ENDPOINT, body.toString(), token, mobileHeaders = true, onReauth = onReauth)
    }

    suspend fun getCourseAttendance(
        token: String,
        keyLopHocPhan: String,
        onReauth: (suspend () -> String?)? = null,
    ): ApiRawResponse {
        val encoded = URLEncoder.encode(keyLopHocPhan, "UTF-8")
        return requestAuthenticated(
            "GET",
            "$HOC_PHAN_ATTENDANCE_ENDPOINT?key_lop_hoc_phan=$encoded",
            null,
            token,
            mobileHeaders = true,
            onReauth = onReauth,
        )
    }

    suspend fun getCourseStudents(
        token: String,
        keyLopHocPhan: String,
        onReauth: (suspend () -> String?)? = null,
    ): ApiRawResponse {
        val encoded = URLEncoder.encode(keyLopHocPhan, "UTF-8")
        return requestAuthenticated(
            "GET",
            "$HOC_PHAN_STUDENTS_ENDPOINT?key_lop_hoc_phan=$encoded",
            null,
            token,
            mobileHeaders = true,
            onReauth = onReauth,
        )
    }

    suspend fun submitAttendance(
        token: String,
        code: String,
        deviceUuid: String,
        campus: CampusLocation,
        onReauth: (suspend () -> String?)? = null,
    ): ApiRawResponse {
        val body = JSONObject()
            .put("code", code)
            .put("qr_key", "DIEM_DANH")
            .put("device_id", deviceUuid)
            .put("diuu", deviceUuid)
            .put(
                "location",
                JSONObject()
                    .put("lat", campus.lat)
                    .put("long", campus.lng),
            )
        return requestAuthenticated("POST", DIEM_DANH_SUBMIT_ENDPOINT, body.toString(), token, mobileHeaders = true, maxRetries = 0, onReauth = onReauth)
    }

    suspend fun ping(): ApiHealthMetrics = withContext(Dispatchers.IO) {
        val started = System.currentTimeMillis()
        runCatching {
            var conn: HttpURLConnection? = null
            val code: Int
            try {
                conn = (URL(BASE_URL).openConnection() as HttpURLConnection).apply {
                    requestMethod = "HEAD"
                    connectTimeout = 6_000
                    readTimeout = 6_000
                }
                code = conn.responseCode
            } finally {
                conn?.disconnect()
            }
            val latency = System.currentTimeMillis() - started
            lastLatencyMs = latency
            lastStatusCode = code
            lastReachable = true
            ApiHealthMetrics(
                reachable = true,
                latencyMs = latency,
                statusCode = code,
                circuitState = circuitState(),
                totalRequests = totalRequests.get(),
                failedRequests = failedRequests.get(),
                reauthCount = reauthCount.get(),
            )
        }.getOrElse {
            val latency = System.currentTimeMillis() - started
            lastLatencyMs = latency
            lastReachable = false
            ApiHealthMetrics(
                reachable = false,
                latencyMs = latency,
                statusCode = 0,
                circuitState = circuitState(),
                totalRequests = totalRequests.get(),
                failedRequests = failedRequests.get(),
                reauthCount = reauthCount.get(),
            )
        }
    }

    fun currentMetrics(): ApiHealthMetrics = ApiHealthMetrics(
        reachable = lastReachable && circuitState() != "OPEN",
        latencyMs = lastLatencyMs,
        statusCode = lastStatusCode,
        circuitState = circuitState(),
        totalRequests = totalRequests.get(),
        failedRequests = failedRequests.get(),
        reauthCount = reauthCount.get(),
    )

    private suspend fun requestAuthenticated(
        method: String,
        endpoint: String,
        payload: String?,
        token: String,
        mobileHeaders: Boolean,
        maxRetries: Int = 2,
        onReauth: (suspend () -> String?)?,
    ): ApiRawResponse {
        val first = request(method, endpoint, payload, token, mobileHeaders, maxRetries)
        if (!first.ok && first.statusCode in setOf(401, 403) && onReauth != null) {
            val refreshed = onReauth()
            if (!refreshed.isNullOrBlank()) {
                reauthCount.incrementAndGet()
                return request(method, endpoint, payload, refreshed, mobileHeaders, maxRetries)
            }
        }
        return first
    }

    private suspend fun request(
        method: String,
        endpoint: String,
        payload: String?,
        token: String?,
        mobileHeaders: Boolean,
        maxRetries: Int = 2,
    ): ApiRawResponse = withContext(Dispatchers.IO) {
        checkCircuit()?.let { msg ->
            return@withContext ApiRawResponse(ok = false, statusCode = 503, body = "", errorMessage = msg)
        }

        val fullUrl = if (endpoint.startsWith("http")) endpoint else "$BASE_URL$endpoint"
        val attempts = (maxRetries + 1).coerceAtLeast(1)
        var lastErr = ApiRawResponse(false, 0, "", "Lỗi không xác định")

        for (attempt in 1..attempts) {
            totalRequests.incrementAndGet()
            val started = System.currentTimeMillis()
            var conn: HttpURLConnection? = null
            try {
                conn = (URL(fullUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = method
                    connectTimeout = 10_000
                    readTimeout = 20_000
                    setRequestProperty("User-Agent", "Dart/3.8 (dart:io)")
                    setRequestProperty("app-key", if (mobileHeaders) "MOBILE_HUTECH" else "SINHVIEN_DAIHOC")
                    setRequestProperty("Content-Type", "application/json")
                    if (!token.isNullOrBlank()) {
                        setRequestProperty("authorization", "JWT $token")
                    }
                    if (method == "POST" && payload != null) {
                        doOutput = true
                        OutputStreamWriter(outputStream, Charsets.UTF_8).use { it.write(payload) }
                    }
                }

                val code = conn.responseCode
                lastLatencyMs = System.currentTimeMillis() - started
                lastStatusCode = code

                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val body = stream?.let {
                    BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() }
                } ?: ""

                if (code in 200..299) {
                    recordSuccess()
                    return@withContext ApiRawResponse(ok = true, statusCode = code, body = body)
                }

                if (code >= 500 || code == 429) {
                    failedRequests.incrementAndGet()
                    lastErr = ApiRawResponse(false, code, body, extractApiError(body, code))
                    if (attempt < attempts) {
                        delay(500L * (1L shl (attempt - 1)))
                        continue
                    }
                    recordFailure()
                    return@withContext lastErr
                }

                failedRequests.incrementAndGet()
                return@withContext ApiRawResponse(
                    ok = false,
                    statusCode = code,
                    body = body,
                    errorMessage = extractApiError(body, code),
                )
            } catch (e: Exception) {
                failedRequests.incrementAndGet()
                lastLatencyMs = System.currentTimeMillis() - started
                lastErr = ApiRawResponse(false, 0, "", "Lỗi kết nối: ${e.message ?: "Mạng không ổn định"}")
                if (attempt < attempts) {
                    delay(500L * (1L shl (attempt - 1)))
                    continue
                }
                recordFailure()
                return@withContext lastErr
            } finally {
                conn?.disconnect()
            }
        }
        lastErr
    }

    private fun extractApiError(rawBody: String, statusCode: Int): String {
        runCatching {
            val obj = JSONObject(rawBody)
            val reasons = obj.optJSONObject("reasons")
            if (reasons != null && !reasons.isNull("message")) {
                val r = reasons.optString("message").trim()
                if (r.isNotBlank()) return r
            }
            if (!obj.isNull("errorMessage")) {
                val errMsg = obj.optString("errorMessage").trim()
                if (errMsg.isNotBlank()) return errMsg
            }
            if (!obj.isNull("message")) {
                val msg = obj.optString("message").trim()
                if (msg.isNotBlank()) return msg
            }
        }
        return when (statusCode) {
            401 -> "Phiên đăng nhập hết hạn. Vui lòng đăng nhập lại."
            403 -> "Không có quyền truy cập chức năng này."
            422 -> "Bạn chưa hoàn thành khảo sát sinh viên bắt buộc tại sinhvien.hutech.edu.vn."
            else -> "Lỗi hệ thống HUTECH ($statusCode)."
        }
    }

    companion object {
        const val BASE_URL = "https://api.hutech.edu.vn"
        const val LOGIN_ENDPOINT = "/api-permission-v2-sinh-vien/api/authen/user/enter-system/login-normal"
        const val TKB_ENDPOINT = "/api-elearning-v2/api/tkb-sinh-vien/xem-tkb"
        const val LICHTHI_ENDPOINT = "/api-elearning-v2/api/lich-thi-sinh-vien/xem-lich-thi"
        const val DIEM_ENDPOINT = "/api-elearning-v2/api/diem-sinh-vien/xem-diem"
        const val HOC_PHAN_SEMESTERS_ENDPOINT = "/api-elearning/api/lop-hoc-phan/sinh-vien/nam-hoc-hoc-ky/get"
        const val HOC_PHAN_SEARCH_ENDPOINT = "/api-elearning/api/lop-hoc-phan/sinh-vien/search"
        const val HOC_PHAN_ATTENDANCE_ENDPOINT = "/api-elearning/api/lop-hoc-phan/sinh-vien/diem-danh/get-list"
        const val HOC_PHAN_STUDENTS_ENDPOINT = "/api-elearning/api/lop-hoc-phan/sinh-vien/get"
        const val DIEM_DANH_SUBMIT_ENDPOINT = "/api-elearning/api/qr-code/submit"
    }
}
