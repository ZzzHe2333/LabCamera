package com.labcamera.android.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.labcamera.android.camera.CameraAdjustments
import com.labcamera.android.camera.enhancementLabels
import com.labcamera.android.data.CameraSettings
import java.util.Locale

@Composable
internal fun ProfessionalDialog(settings: CameraSettings, tuning: CameraAdjustments?, ready: Boolean,
    activeExtension: Boolean, bindingNote: String?, onChange: (CameraSettings) -> Unit, close: () -> Unit) {
    val idle = tuning?.pending != true
    AlertDialog(onDismissRequest = close, title = { Text("专业拍摄") }, text = {
        Column(Modifier.heightIn(max = 500.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Text("拍摄模式", style = MaterialTheme.typography.titleMedium)
            ParamSwitch("快速拍照", settings.fast, idle, { onChange(settings.copy(fast = it)) })
            Text(if (settings.fast) "速度优先" else "画质优先 · 尽量保留可用像素",
                style = MaterialTheme.typography.bodySmall)
            enhancementLabels.forEachIndexed { index, label ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = settings.extension == index, enabled = idle,
                        onClick = { onChange(settings.copy(extension = index)) })
                    Text(label)
                }
            }
            Text(if (!ready) "相机正在初始化" else if (activeExtension) "当前：厂商增强模式"
                else "当前：标准相机模式", style = MaterialTheme.typography.labelLarge)
            bindingNote?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Text("对比实验样品时建议使用标准模式。厂商算法可能改变色彩、曝光和细节；不等同于系统原生相机的完整算法。",
                style = MaterialTheme.typography.bodySmall)
            HorizontalDivider()
            Text("曝光和锁定", style = MaterialTheme.typography.titleMedium)
            if (tuning != null && tuning.exposureSupported) {
                Text(String.format(Locale.ROOT, "曝光补偿  %+.2f EV", tuning.exposureIndex * tuning.evStep))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(enabled = idle && !tuning.aeLocked && tuning.exposureIndex > tuning.minEv,
                        onClick = { tuning.setExposure(tuning.exposureIndex - 1) }) { Text("−") }
                    TextButton(enabled = idle && !tuning.aeLocked,
                        onClick = { tuning.setExposure(0) }) { Text("归零") }
                    OutlinedButton(enabled = idle && !tuning.aeLocked && tuning.exposureIndex < tuning.maxEv,
                        onClick = { tuning.setExposure(tuning.exposureIndex + 1) }) { Text("+") }
                }
                Text(String.format(Locale.ROOT, "设备范围 %+.2f ～ %+.2f EV",
                    tuning.minEv * tuning.evStep, tuning.maxEv * tuning.evStep),
                    style = MaterialTheme.typography.bodySmall)
            } else Text("曝光补偿：当前模式不可用", style = MaterialTheme.typography.bodySmall)
            ParamSwitch("中心对焦锁定（AF）", tuning?.focusLocked == true,
                idle && tuning?.focusSupported == true, { tuning?.setFocusLock(it) })
            ParamSwitch("曝光锁定（AE）", tuning?.aeLocked == true,
                idle && tuning?.aeSupported == true && tuning?.boostEnabled != true,
                { tuning?.let { t -> t.setLocks(it, t.awbLocked) } })
            ParamSwitch("白平衡锁定（AWB）", tuning?.awbLocked == true,
                idle && tuning?.awbSupported == true,
                { tuning?.let { t -> t.setLocks(t.aeLocked, it) } })
            Text("锁定前请对准样品并等取景稳定。AF 锁定会固定中心焦点并暂停缩放/触摸对焦；AE 锁定需关闭闪光灯和暗光增强。换镜头、重启相机或切换比例后需重新锁定。",
                style = MaterialTheme.typography.bodySmall)
            HorizontalDivider()
            Text("Android 15+ 暗光预览", style = MaterialTheme.typography.titleMedium)
            ParamSwitch("暗光自动增强", tuning?.boostEnabled == true,
                idle && tuning?.boostSupported == true && tuning?.aeLocked != true,
                { enabled -> tuning?.setBoost(enabled) { onChange(settings.copy(lowLight = it)) } })
            Text(if (tuning?.boostSupported == true) "开启后仅在暗处自动生效；不是夜景合成。"
                else "当前系统、镜头或厂商模式未提供此能力。",
                style = MaterialTheme.typography.bodySmall)
            if (!idle) LinearProgressIndicator(Modifier.fillMaxWidth())
            tuning?.message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }, confirmButton = { TextButton(onClick = close) { Text("完成") } })
}

@Composable
private fun ParamSwitch(label: String, checked: Boolean, enabled: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(checked = checked, enabled = enabled, onCheckedChange = change)
    }
}
