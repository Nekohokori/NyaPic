package com.nyapic.core.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.nyapic.core.model.ThemeMode
import com.nyapic.core.ui.theme.LocalDarkTheme

/**
 * 新建文件夹 / 重命名共用的名称输入弹窗（浏览页与查看页共用）。
 * 输入框为上下细线、通栏到弹窗边缘的矩形；确定键为蓝色描边长胶囊，取消键在其下方。
 */
@Composable
fun NameInputDialog(
    title: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val light = !LocalDarkTheme.current
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = if (light) Color.White else MaterialTheme.colorScheme.surface,
        ) {
            Column(modifier = Modifier.padding(top = 20.dp, bottom = 12.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
                Spacer(Modifier.height(14.dp))
                NameRectField(value, onValueChange, placeholder, light)
                Spacer(Modifier.height(22.dp))
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val accent = Color(0xFF3478F6)
                    OutlinedButton(
                        onClick = onConfirm,
                        enabled = value.isNotBlank(),
                        modifier = Modifier
                            .fillMaxWidth(0.7f)
                            .height(46.dp),
                        shape = CircleShape,
                        border = BorderStroke(
                            1.5.dp,
                            if (value.isNotBlank()) accent else accent.copy(alpha = 0.4f),
                        ),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = Color.Transparent,
                            contentColor = accent,
                        ),
                    ) {
                        Text(
                            text = confirmLabel,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    // 与“取消”到弹窗底边的距离保持一致
                    Spacer(Modifier.height(12.dp))
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.height(40.dp),
                    ) {
                        Text("取消", style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        }
    }
}

/** 上下细线、通栏到弹窗边缘的矩形输入框。 */
@Composable
private fun NameRectField(
    value: String,
    onValueChange: (String) -> Unit,
    hint: String,
    light: Boolean,
) {
    Column {
        NameDivider(light)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TextStyle(
                    color = if (light) Color(0xFF1B1B1B) else MaterialTheme.colorScheme.onSurface,
                    fontSize = MaterialTheme.typography.bodyLarge.fontSize,
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                decorationBox = { inner ->
                    Box {
                        if (value.isEmpty()) {
                            Text(
                                text = hint,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        inner()
                    }
                },
            )
        }
        NameDivider(light)
    }
}

/** 删除确认弹窗的文案、描边与文字颜色配置。 */
data class DeleteDialogSpec(
    val message: String,
    /** true 表示包含永久删除条目：胶囊描边与文案显红色。 */
    val permanent: Boolean,
    /** 文案是否显红色；引用类提示即使按永久删除处理也保持灰色。 */
    val dangerText: Boolean,
)

/**
 * 删除确认弹窗：与新建文件夹弹窗保持相同的圆角窗口、居中标题与胶囊描边按钮，
 * 去掉输入框后改为居中文案。
 */
@Composable
fun DeleteConfirmDialog(
    spec: DeleteDialogSpec,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    title: String = "删除",
    confirmLabel: String = "删除",
) {
    val light = !LocalDarkTheme.current
    val accent = if (spec.permanent) Color(0xFFE53935) else Color(0xFFFF6F61)
    val messageColor = if (spec.dangerText && spec.permanent) {
        accent
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = if (light) Color.White else MaterialTheme.colorScheme.surface,
        ) {
            Column(modifier = Modifier.padding(top = 20.dp, bottom = 12.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    text = spec.message,
                    style = MaterialTheme.typography.bodyLarge,
                    color = messageColor,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp),
                )
                Spacer(Modifier.height(22.dp))
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    OutlinedButton(
                        onClick = onConfirm,
                        modifier = Modifier
                            .fillMaxWidth(0.7f)
                            .height(46.dp),
                        shape = CircleShape,
                        border = BorderStroke(1.5.dp, accent),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = Color.Transparent,
                            contentColor = accent,
                        ),
                    ) {
                        Text(
                            text = confirmLabel,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.height(40.dp),
                    ) {
                        Text("取消", style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        }
    }
}

/** 编辑模式多选删除的确认文案。 */
fun deleteSelectedDialogSpec(
    total: Int,
    permanentCount: Int,
    singleIsRef: Boolean,
): DeleteDialogSpec {
    if (singleIsRef) {
        val verb = if (permanentCount > 0) "永久删除" else "移入回收站"
        return DeleteDialogSpec(
            message = "确定将所选的1个引用${verb}吗？原文件不会被删除。",
            permanent = permanentCount > 0,
            dangerText = false,
        )
    }
    return when {
        permanentCount <= 0 -> DeleteDialogSpec(
            message = "确定将所选的${total}个项目移入回收站吗？",
            permanent = false,
            dangerText = false,
        )
        permanentCount >= total -> DeleteDialogSpec(
            message = "确定将所选的${total}个项目永久删除吗？",
            permanent = true,
            dangerText = true,
        )
        else -> DeleteDialogSpec(
            message = "确定将所选的${total}个项目删除吗？其中${permanentCount}个项目将被永久删除。",
            permanent = true,
            dangerText = true,
        )
    }
}

/** 查看页单条删除的确认文案。 */
fun deleteSingleDialogSpec(isRef: Boolean, permanent: Boolean): DeleteDialogSpec {
    if (isRef) {
        val verb = if (permanent) "永久删除" else "移入回收站"
        return DeleteDialogSpec(
            message = "确定将此引用${verb}吗？原文件不会被删除。",
            permanent = permanent,
            dangerText = false,
        )
    }
    return if (permanent) {
        DeleteDialogSpec(
            message = "确定将此项目永久删除吗？",
            permanent = true,
            dangerText = true,
        )
    } else {
        DeleteDialogSpec(
            message = "确定将此项目移入回收站吗？",
            permanent = false,
            dangerText = false,
        )
    }
}

/** 回收站彻底删除的确认文案。 */
fun deletePurgeDialogSpec(total: Int): DeleteDialogSpec = DeleteDialogSpec(
    message = "确定将所选的${total}个项目彻底删除吗？",
    permanent = true,
    dangerText = true,
)

@Composable
private fun NameDivider(light: Boolean) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(0.5.dp)
            .background(
                if (light) Color(0x1A000000) else Color(0x1AFFFFFF),
            ),
    )
}
