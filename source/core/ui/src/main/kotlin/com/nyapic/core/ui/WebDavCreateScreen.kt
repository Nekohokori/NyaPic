package com.nyapic.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nyapic.core.data.WebDavClient
import com.nyapic.core.data.WebDavException
import com.nyapic.core.model.ThemeMode
import com.nyapic.core.ui.theme.LocalDarkTheme
import com.nyapic.core.ui.theme.chromeSurface
import kotlinx.coroutines.launch

/**
 * WebDAV 媒体库连接页：输入地址、用户名、密码，点击确认后探测可写性，
 * 成功则回调 [onConnected] 交给上层创建库。
 *
 * [title] 用于区分“创建 / 连接”入口；[openExisting] 为 true 时不要求目录可写，
 * 而是要求目录中已存在 lib.db 与 lib.xml（连接已有媒体库）。
 */
@Composable
fun WebDavCreateScreen(
    onBack: () -> Unit,
    onConnected: suspend (url: String, username: String, password: String) -> Unit,
    title: String = "WebDAV",
    openExisting: Boolean = false,
) {
    val light = !LocalDarkTheme.current
    val tint = if (light) Color(0xFF1B1B1B) else Color.White
    val scope = rememberCoroutineScope()

    var url by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var checking by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val fieldBg = if (light) Color(0xFFF5F5F5) else MaterialTheme.colorScheme.surfaceVariant
    val canConfirm = url.isNotBlank() && !checking

    fun confirm() {
        if (!canConfirm) return
        checking = true
        error = null
        scope.launch {
            try {
                if (openExisting) {
                    if (!WebDavClient.isLibraryRoot(url.trim(), username, password)) {
                        error = "此处不是媒体库"
                        return@launch
                    }
                } else {
                    WebDavClient.checkWritable(url, username, password)
                }
                onConnected(url.trim(), username, password)
            } catch (e: WebDavException) {
                error = e.message
            } catch (e: Exception) {
                error = e.message ?: "连接失败"
            } finally {
                checking = false
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(chromeSurface())
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = "返回",
                    tint = tint,
                    modifier = Modifier.size(33.6.dp),
                )
            }
            Text(
                text = title,
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                color = tint,
                modifier = Modifier.padding(start = 4.dp),
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
        ) {
            Spacer(Modifier.height(8.dp))
            LabeledField("地址", "https://example.com/dav", url, fieldBg, tint) { url = it }
            Spacer(Modifier.height(14.dp))
            LabeledField("用户名", "可选", username, fieldBg, tint) { username = it }
            Spacer(Modifier.height(14.dp))
            LabeledField(
                label = "密码",
                placeholder = "可选",
                value = password,
                bg = fieldBg,
                tint = tint,
                onValueChange = { password = it },
                isPassword = true,
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = if (openExisting) {
                    "地址需包含协议、端口与路径；该路径必须已包含 lib.db 与 lib.xml。"
                } else {
                    "地址需包含协议、端口与路径；仅当该路径可写入时才能创建媒体库。"
                },
                fontSize = 12.sp,
                color = tint.copy(alpha = 0.55f),
            )
            error?.let {
                Spacer(Modifier.height(12.dp))
                Text(text = it, fontSize = 13.sp, color = MaterialTheme.colorScheme.error)
            }
        }

        Button(
            enabled = canConfirm,
            onClick = { confirm() },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .height(50.dp),
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(
                containerColor = Color(0xFF3478F6),
                contentColor = Color.White,
                disabledContainerColor = Color(0xFF3478F6).copy(alpha = 0.4f),
                disabledContentColor = Color.White.copy(alpha = 0.75f),
            ),
        ) {
            if (checking) {
                CircularProgressIndicator(
                    color = Color.White,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(20.dp),
                )
            } else {
                Text(text = "确认", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun LabeledField(
    label: String,
    placeholder: String,
    value: String,
    bg: Color,
    tint: Color,
    isPassword: Boolean = false,
    onValueChange: (String) -> Unit,
) {
    Column {
        Text(
            text = label,
            fontSize = 13.sp,
            color = tint.copy(alpha = 0.7f),
            modifier = Modifier.padding(start = 4.dp, bottom = 6.dp),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .background(bg, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.CenterStart,
        ) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TextStyle(color = tint, fontSize = 15.sp),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                visualTransformation = if (isPassword) PasswordVisualTransformation() else VisualTransformation.None,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                decorationBox = { inner ->
                    Box {
                        if (value.isEmpty()) {
                            Text(
                                text = placeholder,
                                fontSize = 15.sp,
                                color = tint.copy(alpha = 0.4f),
                            )
                        }
                        inner()
                    }
                },
            )
        }
    }
}
