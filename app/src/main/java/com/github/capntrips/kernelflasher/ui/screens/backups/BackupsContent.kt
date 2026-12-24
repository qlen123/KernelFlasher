package com.github.capntrips.kernelflasher.ui.screens.backups

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.github.capntrips.kernelflasher.R
import com.github.capntrips.kernelflasher.common.PartitionUtil
import com.github.capntrips.kernelflasher.common.types.backups.Backup
import com.github.capntrips.kernelflasher.ui.components.DataCard
import com.github.capntrips.kernelflasher.ui.components.DataRow
import com.github.capntrips.kernelflasher.ui.components.DataSet
import com.github.capntrips.kernelflasher.ui.components.ViewButton

@Composable
fun BackupsContent(
  viewModel: BackupsViewModel,
  navController: NavController,
  backupId: String? = null,
  slotSha1: String? = null,
  onView: (String) -> Unit = { navController.navigate("backups/$it") },
  actions: @Composable (Backup) -> Unit = {}
) {
  val backups = viewModel.backups
  val backup = backups[backupId]
  if (backupId != null && backup != null) {
    BackupDetails(backupId, backup)
    AnimatedVisibility(!viewModel.isRefreshing) {
      Column {
        Spacer(Modifier.height(5.dp))
        actions(backup)
        OutlinedButton(
          modifier = Modifier.fillMaxWidth(),
          shape = RoundedCornerShape(4.dp),
          onClick = { viewModel.delete(backupId) { navController.popBackStack() } }
        ) {
          Text(stringResource(R.string.delete))
        }
      }
    }
    return
  }

  DataCard(stringResource(R.string.backups))
  val entries = remember(backups, slotSha1) {
    backups.entries.filter { (_, item) ->
      slotSha1 == null || item.bootSha1 == slotSha1 || item.type == "ak3"
    }.sortedByDescending { it.key }
  }
  if (entries.isEmpty()) {
    Spacer(Modifier.height(32.dp))
    Text(
      stringResource(R.string.no_backups_found),
      modifier = Modifier.fillMaxWidth(),
      textAlign = TextAlign.Center,
      fontStyle = FontStyle.Italic
    )
  }
  for ((id, item) in entries) {
    key(id) {
      Spacer(Modifier.height(16.dp))
      DataCard(
        title = id,
        button = {
          AnimatedVisibility(!viewModel.isRefreshing) {
            ViewButton(onClick = { onView(id) })
          }
        }
      ) {
        val width = remember { mutableIntStateOf(0) }
        if (slotSha1 == null && item.type == "raw") {
          item.bootSha1?.let { HashRow(stringResource(R.string.boot_sha1), it, width) }
        }
        DataRow(
          stringResource(R.string.kernel_version),
          item.kernelVersion,
          mutableMaxWidth = if (slotSha1 == null) width else null,
          clickable = true
        )
      }
    }
  }
}

@Composable
private fun BackupDetails(id: String, backup: Backup) {
  DataCard(id) {
    val width = remember { mutableIntStateOf(0) }
    DataRow(stringResource(R.string.backup_type), backup.type, mutableMaxWidth = width)
    DataRow(
      stringResource(R.string.kernel_version),
      backup.kernelVersion,
      mutableMaxWidth = width,
      clickable = true
    )
    if (backup.type == "raw") {
      backup.bootSha1?.let { HashRow(stringResource(R.string.boot_sha1), it, width) }
      backup.hashes?.let { hashes ->
        val hashWidth = remember { mutableIntStateOf(0) }
        DataSet(stringResource(R.string.hashes)) {
          for (name in PartitionUtil.PartitionNames) {
            hashes.get(name)?.let { HashRow(name, it, hashWidth) }
          }
        }
      }
    }
  }
}

@Composable
private fun HashRow(label: String, hash: String, width: MutableState<Int>) {
  DataRow(
    label = label,
    value = hash.take(8),
    valueStyle = MaterialTheme.typography.titleSmall.copy(
      fontFamily = FontFamily.Monospace,
      fontWeight = FontWeight.Medium
    ),
    mutableMaxWidth = width
  )
}
