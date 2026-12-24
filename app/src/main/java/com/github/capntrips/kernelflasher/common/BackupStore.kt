package com.github.capntrips.kernelflasher.common

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.github.capntrips.kernelflasher.common.extensions.ExtendedFile.readText
import com.github.capntrips.kernelflasher.common.extensions.ExtendedFile.writeText
import com.github.capntrips.kernelflasher.common.types.backups.Backup
import com.topjohnwu.superuser.nio.ExtendedFile
import kotlinx.serialization.json.Json
import java.io.IOException
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.logging.Level
import java.util.logging.Logger

class BackupStore(private val root: ExtendedFile) {
  private val logger = Logger.getLogger("BackupStore")
  private val json = Json { prettyPrint = true }
  private val nameFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd--HH-mm")

  var backups: Map<String, Backup> by mutableStateOf(emptyMap())
    private set

  @Synchronized
  fun refresh() {
    val children = root.listFiles() ?: if (root.exists()) {
      throw IOException("Failed to list backups")
    } else {
      emptyArray()
    }
    backups = buildMap {
      for (directory in children) {
        if (!directory.isDirectory) continue
        val metadata = directory.getChildFile("backup.json")
        if (!metadata.isFile) continue
        try {
          put(directory.name, json.decodeFromString<Backup>(metadata.readText()))
        } catch (e: IOException) {
          logger.log(Level.WARNING, "Cannot read backup ${directory.name}", e)
        } catch (e: IllegalArgumentException) {
          logger.log(Level.WARNING, "Invalid backup ${directory.name}", e)
        }
      }
    }
  }

  fun directory(id: String): ExtendedFile {
    check(id in backups) { "Unknown backup $id" }
    val directory = root.getChildFile(id)
    check(directory.isDirectory) { "Backup $id does not exist" }
    return directory
  }

  fun ensureRoot(): ExtendedFile {
    check(root.isDirectory || root.mkdirs()) { "Failed to create backups directory" }
    return root
  }

  @Synchronized
  fun create(writeFiles: (ExtendedFile) -> Backup): Backup {
    val name = LocalDateTime.now().format(nameFormat)
    val directory = ensureRoot().getChildFile(name)
    check(!directory.exists()) { "Backup $name already exists" }
    check(directory.mkdir()) { "Failed to create backup $name" }
    try {
      val backup = writeFiles(directory)
      writeMetadata(directory, backup)
      backups = backups + (name to backup)
      return backup
    } catch (e: Exception) {
      if (!directory.deleteRecursively()) {
        logger.log(Level.WARNING, "Failed to clean up incomplete backup $name")
      }
      throw e
    }
  }

  fun writeMetadata(directory: ExtendedFile, backup: Backup) {
    val pending = directory.getChildFile("backup.json.tmp")
    pending.writeText(json.encodeToString(backup))
    check(pending.renameTo(directory.getChildFile("backup.json"))) {
      "Failed to save metadata for ${directory.name}"
    }
  }

  @Synchronized
  fun delete(id: String) {
    check(directory(id).deleteRecursively()) { "Failed to delete backup $id" }
    backups = backups - id
  }
}
