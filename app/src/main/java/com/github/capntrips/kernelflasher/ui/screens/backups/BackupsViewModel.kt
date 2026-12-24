package com.github.capntrips.kernelflasher.ui.screens.backups

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.util.Log
import android.widget.Toast
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import com.github.capntrips.kernelflasher.common.BackupStore
import com.github.capntrips.kernelflasher.common.PartitionUtil
import com.github.capntrips.kernelflasher.common.types.backups.Backup
import com.topjohnwu.superuser.Shell
import com.topjohnwu.superuser.nio.ExtendedFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Properties

class BackupsViewModel(
  private val store: BackupStore,
  private val navController: NavController,
  private val _isRefreshing: MutableState<Boolean>
) : ViewModel() {
  companion object {
    const val TAG: String = "KernelFlasher/BackupsState"
  }

  private val _restoreOutput: SnapshotStateList<String> = mutableStateListOf()
  var wasRestored by mutableStateOf(false)
    private set
  private val hashAlgorithm: String = "SHA-256"

  val restoreOutput: List<String>
    get() = _restoreOutput
  val isRefreshing: Boolean
    get() = _isRefreshing.value
  val backups: Map<String, Backup>
    get() = store.backups

  init {
    viewModelScope.launch(Dispatchers.IO) {
      try {
        refresh()
      } catch (e: IOException) {
        Log.e(TAG, "Failed to load backups", e)
      }
    }
  }

  fun refresh() = store.refresh()

  private fun launch(block: suspend () -> Unit) {
    viewModelScope.launch(Dispatchers.IO) {
      _isRefreshing.value = true
      try {
        block()
      } catch (e: Exception) {
        withContext(Dispatchers.Main) {
          Log.e(TAG, e.message, e)
          navController.navigate("error/${Uri.encode(e.message)}") {
            popUpTo("main")
          }
        }
      } finally {
        _isRefreshing.value = false
      }
    }
  }

  private fun addMessage(message: String) {
    viewModelScope.launch(Dispatchers.Main) {
      _restoreOutput.add(message)
    }
  }

  @Suppress("unused")
  @SuppressLint("SdCardPath")
  fun saveLog(context: Context) {
    launch {
      val now = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd--HH-mm"))
      val log = File("/sdcard/Download/restore-log--$now.log")
      log.writeText(restoreOutput.joinToString("\n"))
      withContext(Dispatchers.Main) {
        Toast.makeText(context, "Saved restore log to $log", Toast.LENGTH_SHORT).show()
      }
    }
  }

  private fun restorePartitions(
    context: Context,
    source: ExtendedFile,
    slotSuffix: String,
    partitions: List<String>
  ) {
    var restored = false
    for (partitionName in partitions) {
      val image = source.getChildFile("$partitionName.img")
      if (!image.exists()) continue
      val blockDevice = PartitionUtil.findPartitionBlockDevice(context, partitionName, slotSuffix)
      check(blockDevice != null && blockDevice.exists()) { "Partition $partitionName was not found" }
      addMessage("Restoring $partitionName")
      if (PartitionUtil.isPartitionLogical(context, partitionName)) {
        PartitionUtil.flashLogicalPartition(
          context, image, blockDevice, partitionName, slotSuffix, hashAlgorithm, ::addMessage
        )
      } else {
        PartitionUtil.flashBlockDevice(image, blockDevice, hashAlgorithm)
      }
      restored = true
    }
    check(restored) { "No partitions restored" }
  }

  fun restore(context: Context, slotSuffix: String, id: String, selected: Set<String>) {
    _restoreOutput.clear()
    wasRestored = false
    val backup = backups[id]
    launch {
      checkNotNull(backup) { "Backup $id does not exist" }
      val directory = store.directory(id)
      val partitions = PartitionUtil.PartitionNames.filter { name ->
        backup.hashes == null || (name in selected && backup.hashes.get(name) != null)
      }
      addMessage("Restoring backup $id")
      restorePartitions(context, directory, slotSuffix, partitions)
      addMessage("Backup $id restored")
      wasRestored = true
    }
  }

  fun delete(id: String, callback: () -> Unit) {
    launch {
      store.delete(id)
      withContext(Dispatchers.Main) { callback() }
    }
  }

  @Deprecated("Backup migration will be removed in the first stable release")
  fun migrate(context: Context) {
    launch {
      val oldBackupsDir = File(context.getExternalFilesDir(null), "backups")
      val children = oldBackupsDir.listFiles() ?: return@launch
      val backupsDir = store.ensureRoot()
      for (child in children) {
        if (!child.isDirectory) continue
        val props = Properties()
        File(child, "backup.prop").inputStream().use { props.load(it) }
        val type = props.getProperty("type", "raw")
        val backup = Backup(
          child.name, type, props.getProperty("kernel"),
          bootSha1 = if (type == "raw") props.getProperty("sha1") else null,
          filename = if (type == "ak3") "ak3.zip" else null
        )
        val dest = backupsDir.getChildFile(child.name)
        check(!dest.exists()) { "Backup ${child.name} already exists" }
        check(Shell.cmd("mv $child $dest").exec().isSuccess) { "Failed to migrate ${child.name}" }
        store.writeMetadata(dest, backup)
        dest.getChildFile("backup.prop").delete()
      }
      oldBackupsDir.delete()
      refresh()
    }
  }
}
