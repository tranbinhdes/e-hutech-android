package vn.ehutech.pro.ui.components

import android.app.Activity
import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.School
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.FilterQuality
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import vn.ehutech.pro.R
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import vn.ehutech.pro.data.model.SavedAccount
import vn.ehutech.pro.ui.MainTab
import vn.ehutech.pro.ui.theme.HutechColors
import vn.ehutech.pro.ui.theme.HutechRadius

@Composable
fun BentoCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    borderColor: Color = MaterialTheme.colorScheme.outline,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = HutechRadius.Card
    Card(
        modifier = modifier.then(if (onClick != null) Modifier.clip(shape).clickable(onClick = onClick) else Modifier),
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = BorderStroke(1.dp, borderColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp), content = content)
    }
}

@Composable
fun StatusPill(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = HutechRadius.Pill,
        color = color.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.35f)),
    ) {
        Text(
            text = text,
            color = color,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

@Composable
fun SectionHeader(
    title: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (actionLabel != null && onAction != null) {
            Text(
                text = actionLabel,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onAction)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
            )
        }
    }
}

/**
 * Floating Pill Bottom Navigation Bar với nút Điểm Danh nổi ở giữa (thuần Compose, 0 crash OEM).
 */
@Composable
fun FloatingGlassNavBar(
    selectedTab: MainTab,
    onSelectTab: (MainTab) -> Unit,
    onQuickAttendance: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pillShape = HutechRadius.NavPill
    val surfaceColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f)
    val borderColor = MaterialTheme.colorScheme.outline

    val fontScale = LocalConfiguration.current.fontScale.coerceAtLeast(1f)
    val compactCenterSize = if (fontScale > 1.3f) 48.dp else 50.dp

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp),
            shape = pillShape,
            color = surfaceColor,
            border = BorderStroke(1.dp, borderColor),
            shadowElevation = 12.dp,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceAround,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                NavTabItem(
                    icon = Icons.Rounded.Dashboard,
                    label = "Trang chủ",
                    selected = selectedTab == MainTab.HOME,
                    onClick = { onSelectTab(MainTab.HOME) },
                    modifier = Modifier.weight(1f),
                )
                NavTabItem(
                    icon = Icons.Rounded.CalendarMonth,
                    label = "Lịch học",
                    selected = selectedTab == MainTab.SCHEDULE,
                    onClick = { onSelectTab(MainTab.SCHEDULE) },
                    modifier = Modifier.weight(1f),
                )

                // Center Quick Attendance Button
                Box(
                    modifier = Modifier
                        .size(compactCenterSize)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                listOf(HutechColors.CobaltLight, HutechColors.CobaltDark),
                            ),
                        )
                        .clickable(onClick = onQuickAttendance),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.QrCodeScanner,
                        contentDescription = "Điểm danh nhanh",
                        tint = Color.White,
                        modifier = Modifier.size(22.dp),
                    )
                }

                NavTabItem(
                    icon = Icons.Rounded.School,
                    label = "Học tập",
                    selected = selectedTab == MainTab.ACADEMICS,
                    onClick = { onSelectTab(MainTab.ACADEMICS) },
                    modifier = Modifier.weight(1f),
                )
                NavTabItem(
                    icon = Icons.Rounded.Apps,
                    label = "Tiện ích",
                    selected = selectedTab == MainTab.UTILITIES,
                    onClick = { onSelectTab(MainTab.UTILITIES) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun NavTabItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val fontScale = LocalConfiguration.current.fontScale.coerceAtLeast(1f)
    // Giới hạn tỉ lệ phóng nhãn thanh điều hướng ở font200 (tối đa 1.25x) để không đè chữ ở màn 320dp
    val clampedLabelSp = (10f * (fontScale.coerceAtMost(1.25f) / fontScale)).sp
    val contentColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        label = "navTint",
    )
    Column(
        modifier = modifier
            .clip(HutechRadius.Tile)
            .clickable(onClick = onClick)
            .padding(horizontal = 2.dp, vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = contentColor,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            color = contentColor,
            fontSize = clampedLabelSp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Thẻ Sinh Viên Số:
 * - Tab `QR`: tối giản chỉ có tiêu đề "Thẻ sinh viên" và mã QR thật (ISO/IEC 18004) để quét nhanh.
 * - Tab `Thẻ`: giả lập bố cục phôi thẻ sinh viên HUTECH ngang gọn gàng kèm mã QR góc phải.
 * - Tự động tăng độ sáng màn hình lên tối đa khi mở và trả về mức cũ khi đóng.
 */
private val qrBitmapCache = ConcurrentHashMap<String, Bitmap>()

@Composable
fun StudentIdCardDialog(
    account: SavedAccount,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    DisposableEffect(Unit) {
        val window = (context as? Activity)?.window
        val originalBrightness = window?.attributes?.screenBrightness ?: -1f
        window?.let { w ->
            val lp = w.attributes
            lp.screenBrightness = 1.0f
            w.attributes = lp
        }
        onDispose {
            window?.let { w ->
                val lp = w.attributes
                lp.screenBrightness = originalBrightness
                w.attributes = lp
            }
        }
    }

    var selectedTab by remember { mutableStateOf(0) } // 0 = QR, 1 = Thẻ
    var qrBitmap by remember(account.username) { mutableStateOf(qrBitmapCache[account.username]) }
    LaunchedEffect(account.username) {
        if (qrBitmap == null) {
            val generated = withContext(Dispatchers.Default) {
                generateRealQrBitmap(account.username, 256)
            }
            if (generated != null) {
                qrBitmapCache[account.username] = generated
                qrBitmap = generated
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            shape = HutechRadius.Hero,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Header: "Thẻ sinh viên" + tab switcher QR | Thẻ + nút đóng
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Thẻ sinh viên",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .clip(HutechRadius.Compact)
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .padding(3.dp),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            IdTabChip("QR", selectedTab == 0) { selectedTab = 0 }
                            IdTabChip("Thẻ", selectedTab == 1) { selectedTab = 1 }
                        }
                        IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "Đóng",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }

                if (selectedTab == 0) {
                    // Tab QR tối giản: chỉ hiện mã QR thật
                    Surface(
                        shape = HutechRadius.Card,
                        color = Color.White,
                        border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 24.dp, horizontal = 16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            val bmp = qrBitmap
                            if (bmp != null) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "Thẻ sinh viên ${account.username}",
                                    contentScale = ContentScale.Fit,
                                    filterQuality = FilterQuality.None,
                                    modifier = Modifier.size(224.dp),
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = account.username,
                                color = Color(0xFF0F172A),
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 16.sp,
                                letterSpacing = 1.6.sp,
                            )
                        }
                    }
                } else {
                    // Tab Thẻ: giả lập phôi thẻ sinh viên HUTECH ngang (tỉ lệ 1.586:1)
                    SimulatedStudentIdCard(
                        account = account,
                        qrBitmap = qrBitmap,
                    )
                }
            }
        }
    }
}

@Composable
private fun IdTabChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(8.dp),
        color = if (selected) MaterialTheme.colorScheme.surface else Color.Transparent,
        border = if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)) else null,
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
        )
    }
}

@Composable
private fun SimulatedStudentIdCard(
    account: SavedAccount,
    qrBitmap: Bitmap?,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 196.dp),
        shape = HutechRadius.Tile,
        border = BorderStroke(1.dp, Color(0xFFCBD5E1)),
        shadowElevation = 4.dp,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        listOf(Color(0xFFEFF6FF), Color(0xFFFFFFFF), Color(0xFFDBEAFE)),
                    ),
                )
                .padding(14.dp),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Header phôi thẻ HUTECH
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.hutech_logo_crest),
                        contentDescription = "Biểu trưng HUTECH",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.height(40.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "HUTECH",
                            color = Color(0xFF0284C7),
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 0.8.sp,
                            lineHeight = 18.sp,
                        )
                        Text(
                            text = "Đại học Công nghệ Tp.HCM",
                            color = Color(0xFFDC2626),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            lineHeight = 12.sp,
                        )
                        Text(
                            text = "Tri thức - Đạo đức - Sáng tạo",
                            color = Color(0xFF334155),
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Medium,
                            lineHeight = 11.sp,
                        )
                    }
                }

                // Tiêu đề THẺ SINH VIÊN
                Text(
                    text = "THẺ SINH VIÊN",
                    color = Color(0xFF0369A1),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.6.sp,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                )

                // Thân thẻ: Ảnh thẻ bên trái | Thông tin SV ở giữa | QR góc phải
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    // Khung ảnh thẻ nền xanh
                    Box(
                        modifier = Modifier
                            .width(62.dp)
                            .height(82.dp)
                            .clip(HutechRadius.Micro)
                            .background(Color(0xFF0284C7)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Rounded.Person,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.9f),
                            modifier = Modifier.size(40.dp),
                        )
                    }

                    // Thông tin chính
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "Họ tên:",
                            color = Color(0xFF334155),
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Medium,
                            lineHeight = 10.sp,
                        )
                        Text(
                            text = account.fullName.uppercase(),
                            color = Color(0xFF0F172A),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            lineHeight = 13.sp,
                        )
                        Spacer(Modifier.height(2.dp))
                        CardInfoLine("MSSV:", account.username)
                        if (account.classCode.isNotBlank()) {
                            CardInfoLine("Lớp:", account.classCode)
                        }
                        if (account.cohort.isNotBlank()) {
                            CardInfoLine("Khóa:", account.cohort)
                        }
                    }

                    // Mã QR nhỏ góc dưới phải giống thẻ thật
                    if (qrBitmap != null) {
                        Surface(
                            shape = HutechRadius.Micro,
                            color = Color.White,
                            border = BorderStroke(0.5.dp, Color(0xFFCBD5E1)),
                        ) {
                            Image(
                                bitmap = qrBitmap.asImageBitmap(),
                                contentDescription = "QR ${account.username}",
                                contentScale = ContentScale.Fit,
                                filterQuality = FilterQuality.None,
                                modifier = Modifier
                                    .size(56.dp)
                                    .padding(3.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CardInfoLine(label: String, value: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
            text = label,
            color = Color(0xFF334155),
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            lineHeight = 12.sp,
        )
        Text(
            text = value,
            color = Color(0xFF0F172A),
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 12.sp,
        )
    }
}

private fun generateRealQrBitmap(content: String, sizePx: Int): Bitmap? {
    if (content.isBlank()) return null
    return runCatching {
        val hints = mapOf(
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
            EncodeHintType.MARGIN to 2,
            EncodeHintType.CHARACTER_SET to "UTF-8",
        )
        val matrix = MultiFormatWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
        val pixels = IntArray(sizePx * sizePx)
        for (y in 0 until sizePx) {
            val offset = y * sizePx
            for (x in 0 until sizePx) {
                pixels[offset + x] = if (matrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE
            }
        }
        Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, sizePx, 0, 0, sizePx, sizePx)
        }
    }.getOrNull()
}
