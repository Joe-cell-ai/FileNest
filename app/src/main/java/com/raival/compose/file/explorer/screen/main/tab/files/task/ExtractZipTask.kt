package com.raival.compose.file.explorer.screen.main.tab.files.task

import com.raival.compose.file.explorer.App.Companion.globalClass
import com.raival.compose.file.explorer.App.Companion.logger
import com.raival.compose.file.explorer.R
import com.raival.compose.file.explorer.common.emptyString
import com.raival.compose.file.explorer.common.toFormattedDate
import com.raival.compose.file.explorer.screen.main.tab.files.holder.LocalFileHolder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.model.FileHeader
import java.io.File
import java.io.FileOutputStream

class ExtractZipTask(
    private val archive: LocalFileHolder
) : Task() {
    private var parameters: ExtractZipTaskParameters? = null
    private val createdFiles = linkedSetOf<File>()
    private val createdDirectories = linkedSetOf<File>()

    override val metadata = run {
        val time = System.currentTimeMillis().toFormattedDate()
        TaskMetadata(
            id = id,
            creationTime = time,
            title = globalClass.getString(R.string.extract),
            subtitle = globalClass.getString(R.string.task_subtitle, 1),
            displayDetails = archive.displayName,
            fullDetails = archive.displayName + "\n\n" + time,
            isCancellable = true,
            canMoveToBackground = true
        )
    }

    override val progressMonitor = TaskProgressMonitor(
        status = TaskStatus.PENDING,
        taskTitle = metadata.title
    )

    override fun getCurrentStatus() = progressMonitor.status

    override suspend fun validate(): Boolean =
        archive.file.isFile &&
            archive.file.extension.equals("zip", ignoreCase = true) &&
            archive.file.canRead()

    override fun setParameters(params: TaskParameters) {
        parameters = params as? ExtractZipTaskParameters
    }

    override suspend fun run() {
        val params = parameters
        if (params == null) {
            fail(globalClass.getString(R.string.unable_to_continue_task))
            return
        }
        run(params)
    }

    override suspend fun run(params: TaskParameters) {
        parameters = params as? ExtractZipTaskParameters
        val destination = parameters?.destination?.file
        if (destination == null || !destination.isDirectory || !destination.canWrite()) {
            fail(globalClass.getString(R.string.task_summary_missing_destination))
            return
        }
        if (!validate()) {
            fail(globalClass.getString(R.string.file_no_longer_exists))
            return
        }

        aborted = false
        protect = false
        createdFiles.clear()
        createdDirectories.clear()
        progressMonitor.apply {
            status = TaskStatus.RUNNING
            processName = globalClass.getString(R.string.preparing)
            progress = 0f
            summary = emptyString
            contentName = emptyString
        }

        try {
            withContext(Dispatchers.IO) {
                ZipFile(archive.file).use { zip ->
                    val headers = zip.fileHeaders
                    if (headers.isEmpty()) {
                        progressMonitor.apply {
                            status = TaskStatus.SUCCESS
                            progress = 1f
                            processName = globalClass.getString(R.string.completed)
                            summary = globalClass.getString(R.string.archive_is_empty)
                        }
                        return@withContext
                    }

                    progressMonitor.apply {
                        totalContent = headers.size
                        processName = globalClass.getString(R.string.extracting)
                    }

                    val extractionRoot = createUniqueDirectory(
                        destination,
                        archive.file.nameWithoutExtension.ifBlank { "Extracted" }
                    )
                    if (headers.size > MAX_ENTRIES) error("ZIP archive contains too many entries")
                    var totalBytes = 0L
                    headers.forEachIndexed { index, header ->
                        if (aborted) throw ExtractionCancelledException()
                        val segments = validatedEntrySegments(header.fileName)
                        val target = resolveSafeTarget(extractionRoot, segments, header.isDirectory)
                        ensureDirectories(extractionRoot, target.parentFile ?: extractionRoot)

                        if (header.isDirectory) {
                            if (!target.exists()) {
                                if (!target.mkdir()) error("Cannot create folder: ${target.name}")
                                createdDirectories.add(target)
                            } else if (!target.isDirectory) {
                                error("A file blocks the archive folder: ${target.name}")
                            }
                        } else {
                            val entrySize = header.uncompressedSize
                            if (entrySize > MAX_ENTRY_BYTES) error("ZIP entry exceeds the extraction size limit")
                            val output = createNonOverwritingFile(target)
                            createdFiles.add(output)
                            progressMonitor.apply {
                                contentName = header.fileName
                                remainingContent = headers.size - index - 1
                                progress = index.toFloat() / headers.size
                            }

                            zip.getInputStream(header).use { input ->
                                FileOutputStream(output).use { stream ->
                                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                                    var copied = 0L
                                    while (true) {
                                        if (aborted) throw ExtractionCancelledException()
                                        val count = input.read(buffer)
                                        if (count < 0) break
                                        copied += count
                                        totalBytes += count
                                        if (copied > MAX_ENTRY_BYTES) error("ZIP entry exceeds the extraction size limit")
                                        if (totalBytes > MAX_TOTAL_BYTES) error("ZIP archive exceeds the extraction size limit")
                                        stream.write(buffer, 0, count)
                                    }
                                }
                            }
                        }

                        progressMonitor.apply {
                            contentName = header.fileName
                            remainingContent = headers.size - index - 1
                            progress = (index + 1f) / headers.size
                        }
                    }
                }
            }

            if (aborted) {
                rollbackCreatedContent()
                pause()
            } else {
                progressMonitor.apply {
                    status = TaskStatus.SUCCESS
                    progress = 1f
                    processName = globalClass.getString(R.string.completed)
                    summary = globalClass.getString(R.string.zip_extraction_completed)
                }
            }
        } catch (_: ExtractionCancelledException) {
            rollbackCreatedContent()
            pause()
        } catch (error: Exception) {
            logger.logError(error)
            rollbackCreatedContent()
            fail(globalClass.resources.getString(
                R.string.task_summary_failed,
                error.message ?: globalClass.getString(R.string.unknown_error)
            ))
        }
    }

    override suspend fun continueTask() {
        parameters?.let { run(it) } ?: fail(globalClass.getString(R.string.unable_to_continue_task))
    }

    private fun fail(message: String) {
        progressMonitor.apply {
            status = TaskStatus.FAILED
            summary = message
            processName = globalClass.getString(R.string.task_failed)
        }
    }

    private fun pause() {
        progressMonitor.apply {
            status = TaskStatus.PAUSED
            summary = globalClass.getString(R.string.task_aborted)
            processName = globalClass.getString(R.string.task_paused)
        }
    }

    private fun validatedEntrySegments(rawName: String): List<String> {
        require(rawName.isNotBlank()) { "Archive contains an empty path" }
        val normalized = rawName.replace('\\', '/')
        require(!normalized.startsWith('/') && !normalized.contains('\u0000')) {
            "Unsafe ZIP entry path"
        }
        val rawSegments = normalized.split('/')
        val segments = if (normalized.endsWith('/')) rawSegments.dropLast(1) else rawSegments
        require(segments.isNotEmpty() && segments.all { it.isNotBlank() }) {
            "ZIP entry contains an empty path segment"
        }
        require(segments.none { it == "." || it == ".." }) { "Unsafe ZIP entry path" }
        return segments
    }

    private fun resolveSafeTarget(root: File, segments: List<String>, isDirectory: Boolean): File {
        val rootPath = root.canonicalFile
        var candidate = rootPath
        segments.forEachIndexed { index, segment ->
            candidate = File(candidate, segment)
            val canonical = candidate.canonicalFile
            require(canonical.toPath().startsWith(rootPath.toPath())) { "ZIP entry escapes the destination folder" }
            if (index < segments.lastIndex && canonical.exists() && !canonical.isDirectory) {
                candidate = uniqueSibling(canonical)
            }
        }
        val canonical = candidate.canonicalFile
        require(canonical.toPath().startsWith(rootPath.toPath())) { "ZIP entry escapes the destination folder" }
        return if (isDirectory && canonical.exists() && !canonical.isDirectory) uniqueSibling(canonical) else canonical
    }

    private fun ensureDirectories(root: File, directory: File) {
        val rootPath = root.canonicalFile.toPath()
        val targetPath = directory.canonicalFile.toPath()
        require(targetPath.startsWith(rootPath)) { "ZIP entry escapes the destination folder" }
        val missing = ArrayDeque<File>()
        var current: File? = directory
        while (current != null && current != root && !current.exists()) {
            missing.addFirst(current)
            current = current.parentFile
        }
        if (current == null || !current.isDirectory) error("Cannot create extraction directory")
        missing.forEach {
            if (!it.mkdir()) error("Cannot create folder: ${it.name}")
            createdDirectories.add(it)
        }
    }

    private fun createUniqueDirectory(parent: File, requestedName: String): File {
        val baseName = requestedName.trim().ifBlank { "Extracted" }
        var index = 0
        var candidate: File
        do {
            val suffix = if (index == 0) emptyString else " ($index)"
            candidate = File(parent, baseName + suffix)
            index++
        } while (candidate.exists())
        if (!candidate.mkdir()) error("Cannot create extraction folder: ${candidate.name}")
        createdDirectories.add(candidate)
        return candidate
    }

    private fun createNonOverwritingFile(requested: File): File {
        var candidate = requested
        var index = 1
        while (candidate.exists()) {
            candidate = uniqueSibling(requested, index++)
        }
        if (!candidate.createNewFile()) error("Cannot create file: ${candidate.name}")
        return candidate
    }

    private fun uniqueSibling(file: File, firstIndex: Int = 1): File {
        val extension = file.extension
        val baseName = if (extension.isEmpty()) file.name else file.nameWithoutExtension
        var index = firstIndex
        var candidate: File
        do {
            val name = if (extension.isEmpty()) "$baseName ($index)" else "$baseName ($index).$extension"
            candidate = File(file.parentFile, name)
            index++
        } while (candidate.exists())
        return candidate
    }

    private fun rollbackCreatedContent() {
        createdFiles.toList().asReversed().forEach { runCatching { it.delete() } }
        createdDirectories.toList().asReversed().forEach { directory ->
            runCatching { if (directory.listFiles().isNullOrEmpty()) directory.delete() }
        }
        createdFiles.clear()
        createdDirectories.clear()
    }

    private class ExtractionCancelledException : RuntimeException()

    private companion object {
        const val MAX_ENTRIES = 5_000
        const val MAX_ENTRY_BYTES = 134_217_728L
        const val MAX_TOTAL_BYTES = 536_870_912L
    }
}
