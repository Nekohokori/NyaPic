package com.nyapic.core.ui

/** 英文界面翻译表：根据设备系统语言自动切换，简体中文环境直接显示原文。 */
internal fun translateUiText(text: String): String {
    if (text.isEmpty()) return text
    staticTranslations[text]?.let { return it }
    translateDynamicText(text)?.let { return it }
    return text
}

private val extraTranslations: Map<String, String> = mapOf(
    "internet搜索" to "Internet Search",
    "原站链接" to "Source link",
    "必应国际版" to "Bing International",
    "必应中国版" to "Bing China",
    "✓ 百度" to "✓ Baidu",
    "✓ 必应国际版" to "✓ Bing International",
    "✓ 必应中国版" to "✓ Bing China",
    "列表" to "List",
    "✓ 列表" to "✓ List",
    "媒体墙" to "Media wall",
    "✓ 媒体墙" to "✓ Media wall",
    "解析失败" to "Failed to parse",
    "Bilibili 视频" to "Bilibili Video",
    "Bilibili图文" to "Bilibili Articles",
    "✓ Bilibili图文" to "✓ Bilibili Articles",
    "视频" to "Video",
    "暂不支持播放此视频" to "Playback is not supported for this video",
    "无法解析视频信息" to "Unable to parse video info",
    "视频加载失败" to "Failed to load video",
    "视频播放失败" to "Playback failed",
    "视频链接" to "Video link",
    "视频时长" to "Duration",
    "UP主" to "Uploader",
    "视频链接：{0}" to "Video link: {0}",
    "视频链接：无法解析" to "Video link: Unable to parse",
    "视频时长：{0}" to "Duration: {0}",
    "视频时长：无法解析" to "Duration: Unable to parse",
    "分辨率：{0}" to "Resolution: {0}",
    "分辨率：无法解析" to "Resolution: Unable to parse",
    "UP主：{0}" to "Uploader: {0}",
    "UP主：无法解析" to "Uploader: Unable to parse",
    "已复制视频链接" to "Copied video link",
    "已复制视频时长" to "Copied duration",
    "已复制分辨率" to "Copied resolution",
    "已复制UP主" to "Copied uploader",
    "名称 ↑" to "Name ↑",
    "名称 ↓" to "Name ↓",
    "时间 ↑" to "Time ↑",
    "时间 ↓" to "Time ↓",
    "大小 ↑" to "Size ↑",
    "大小 ↓" to "Size ↓",
    "类型 ↑" to "Type ↑",
    "类型 ↓" to "Type ↓",
    "✓ 时间" to "✓ Time",
    "✓ 类型" to "✓ Type",
    "✓ 位置" to "✓ Location",
)

private val staticTranslations: Map<String, String> by lazy {
    StaticTranslationsPart1 + StaticTranslationsPart2 + StaticTranslationsPart3 + extraTranslations
}

private val placeholderRegex = Regex("\\{(\\d+)\\}")

private fun template(zh: String, en: String): Pair<Regex, String> {
    val builder = StringBuilder("^")
    var last = 0
    for (match in placeholderRegex.findAll(zh)) {
        builder.append(Regex.escape(zh.substring(last, match.range.first)))
        builder.append("(.+?)")
        last = match.range.last + 1
    }
    builder.append(Regex.escape(zh.substring(last)))
    builder.append("$")
    return Regex(builder.toString()) to en
}

private fun applyTemplate(template: Pair<Regex, String>, input: String): String? {
    val match = template.first.matchEntire(input) ?: return null
    return placeholderRegex.replace(template.second) { result ->
        val index = result.groupValues[1].toIntOrNull()
        val groupIndex = if (index != null) index + 1 else -1
        if (groupIndex in 1 until match.groupValues.size) match.groupValues[groupIndex] else result.value
    }
}

private val englishMonths = listOf(
    "January", "February", "March", "April", "May", "June",
    "July", "August", "September", "October", "November", "December",
)

private val yearMonthRegex = Regex("^(\\d{4})年(\\d{1,2})月$")
private val yearRegex = Regex("^(\\d{4})年$")
private val monthRegex = Regex("^(\\d{1,2})月$")

private fun translateDynamicText(text: String): String? {
    yearMonthRegex.matchEntire(text)?.let {
        val year = it.groupValues[1]
        val month = it.groupValues[2].toIntOrNull()
        if (month != null && month in 1..12) return "${englishMonths[month - 1]} $year"
    }
    yearRegex.matchEntire(text)?.let { return it.groupValues[1] }
    monthRegex.matchEntire(text)?.let {
        val month = it.groupValues[1].toIntOrNull()
        if (month != null && month in 1..12) return englishMonths[month - 1]
    }
    templateTranslations.forEach { template ->
        applyTemplate(template, text)?.let { return it }
    }
    return null
}

private val templateTranslations: List<Pair<Regex, String>> by lazy {
    listOf(
        template(" · {0} 项", " · {0} items"),
        template("{0} 项", "{0} items"),
        template("{0} 个条目", "{0} items"),
        template("资源链接：无法解析", "Resource link: Unable to parse"),
        template("原站链接：无法解析", "Source link: Unable to parse"),
        template("原网站链接：无法解析", "Source link: Unable to parse"),
        template("分辨率：无法解析", "Resolution: Unable to parse"),
        template("资源链接：{0}", "Resource link: {0}"),
        template("原站链接：{0}", "Source link: {0}"),
        template("原网站链接：{0}", "Source link: {0}"),
        template("分辨率：{0}", "Resolution: {0}"),
        template("{0} 开发中", "{0} is under development"),
        template("{0} 个引用无法解析源文件，已跳过", "{0} references could not resolve source files and were skipped"),
        template("，{0} 项未完成", ", {0} items incomplete"),
        template("{0} 项未完成：{1}", "{0} items incomplete: {1}"),
        template("查询媒体库失败: {0}", "Failed to query library: {0}"),
        template("创建目录失败（{0}）：{1}", "Failed to create directory ({0}): {1}"),
        template("读取源文件失败（{0}）：{1}", "Failed to read source file ({0}): {1}"),
        template("读取源文件失败：{0}", "Failed to read source file: {0}"),
        template("服务器返回错误（{0}）", "Server returned error ({0})"),
        template("复制失败（{0}）{1}：{2} -> {3}", "Copy failed ({0}){1}: {2} -> {3}"),
        template("移动失败（{0}）{1}：{2} -> {3}", "Move failed ({0}){1}: {2} -> {3}"),
        template("该地址指向的是文件，请改选“引用媒体”：{0}", "This address points to a file. Choose \"Reference Media\" instead: {0}"),
        template("列出文件失败（{0}）", "Failed to list files ({0})"),
        template("目标路径不可写（{0}）", "Target path is not writable ({0})"),
        template("全量扫描完成：{0} 项", "Full scan complete: {0} items"),
        template("全量扫描完成：扫描 {0} 项", "Full scan complete: scanned {0} items"),
        template("扫描完成：新增 {0}，更新 {1}，移除 {2}", "Scan complete: {0} added, {1} updated, {2} removed"),
        template("新增 {0}，更新 {1}，移除 {2}", "{0} added, {1} updated, {2} removed"),
        template("删除「{0}」会将其从 {1} 个条目上移除，确定继续吗？", "Deleting \"{0}\" will remove it from {1} items. Continue?"),
        template("上传失败（{0}）：{1}", "Upload failed ({0}): {1}"),
        template("下载失败（{0}）：{1}", "Download failed ({0}): {1}"),
        template("下载失败：HTTP {0}", "Download failed: HTTP {0}"),
        template("写入目标文件失败（{0}）：{1}", "Failed to write target file ({0}): {1}"),
        template("无法读取引用信息（nodeId={0}）", "Failed to read reference info (nodeId={0})"),
        template("无法连接到服务器：{0}", "Unable to connect to server: {0}"),
        template("无法写入目标路径：{0}", "Unable to write to target path: {0}"),
        template("原生库调用失败: {0}", "Native library call failed: {0}"),
        template("源文件不存在：{0}", "Source file does not exist: {0}"),
        template("选择来源 · {0}", "Choose source · {0}"),
        template("完成 {0}/{1} 项，{2} 项失败", "Completed {0}/{1} items, {2} failed"),
        template("确定将所选的{0}个项目彻底删除吗？", "Permanently delete the selected {0} items?"),
        template("确定将所选的{0}个项目删除吗？其中{1}个项目将被永久删除。", "Delete the selected {0} items? {1} of them will be permanently deleted."),
        template("确定将所选的{0}个项目移入回收站吗？", "Move the selected {0} items to the recycle bin?"),
        template("确定将所选的{0}个项目永久删除吗？", "Permanently delete the selected {0} items?"),
        template("确定将所选的{0}个引用移入回收站吗？原文件不会被删除。", "Move the selected {0} references to the recycle bin? The original files will not be deleted."),
        template("确定将所选的{0}个引用永久删除吗？原文件不会被删除。", "Permanently delete the selected {0} references? The original files will not be deleted."),
        template("确定将此引用移入回收站吗？原文件不会被删除。", "Move this reference to the recycle bin? The original file will not be deleted."),
        template("确定将此引用永久删除吗？原文件不会被删除。", "Permanently delete this reference? The original file will not be deleted."),
        template("确定将此引用{0}吗？原文件不会被删除。", "{0} this reference? The original file will not be deleted."),
        template("已创建标签「{0}」", "Tag \"{0}\" created"),
        template("已创建媒体库「{0}」", "Library \"{0}\" created"),
        template("已打开媒体库「{0}」", "Library \"{0}\" opened"),
        template("已连接媒体库「{0}」", "Library \"{0}\" connected"),
        template("已复制 {0} 项，可在浏览页粘贴", "Copied {0} items, paste them in Browse"),
        template("已复制 {0} 个引用，{1} 个失败", "Copied {0} references, {1} failed"),
        template("已复制 {0} 个标签", "Copied {0} tags"),
        template("已复制 {0} 项", "Copied {0} items"),
        template("已复制 {0} 个引用", "Copied {0} references"),
        template("已复制资源链接", "Copied resource link"),
        template("已复制原站链接", "Copied source link"),
        template("已复制原网站链接", "Copied source link"),
        template("已复制分辨率", "Copied resolution"),
        template("已复制图片链接", "Copied image link"),
        template("已复制“{0}”", "Copied \"{0}\""),
        template("已复制{0}", "Copied {0}"),
        template("已还原 {0} 项，部分条目还原失败", "Restored {0} items, some failed"),
        template("已还原 {0} 项", "Restored {0} items"),
        template("已缓存“{0}”", "Cached \"{0}\""),
        template("正在缓存“{0}”", "Caching \"{0}\""),
        template("正在下载“{0}”…", "Downloading \"{0}\"..."),
        template("正在下载“{0}”", "Downloading \"{0}\""),
        template("已剪切 {0} 项", "Cut {0} items"),
        template("已删除 {0} 项", "Deleted {0} items"),
        template("已删除“{0}”", "Deleted \"{0}\""),
        template("已彻底删除 {0} 项", "Permanently deleted {0} items"),
        template("已永久删除 {0} 项", "Permanently deleted {0} items"),
        template("已移入回收站 {0} 项，永久删除 {1} 项", "Moved {0} items to recycle bin, permanently deleted {1}"),
        template("已添加 {0} 个来源", "Added {0} sources"),
        template("已选 {0} 项", "{0} selected"),
        template("已移动 {0} 项", "Moved {0} items"),
        template("已引用“{0}”", "Referenced \"{0}\""),
        template("已粘贴标签到 {0} 个条目", "Pasted tags to {0} items"),
        template("以下项目无法移入回收站：{0}。确定永久删除吗？此操作不可恢复。", "The following items cannot be moved to the recycle bin: {0}. Permanently delete them? This action cannot be undone."),
        template("以下项目无法移入回收站：{0}", "The following items cannot be moved to the recycle bin: {0}"),
        template("粘贴 {0} 项", "Paste {0} items"),
    )
}
