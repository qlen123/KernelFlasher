package com.github.capntrips.kernelflasher.ui.screens.backups

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.ExperimentalUnitApi
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.github.capntrips.kernelflasher.R
import com.github.capntrips.kernelflasher.common.PartitionUtil
import com.github.capntrips.kernelflasher.ui.components.DataCard
import com.github.capntrips.kernelflasher.ui.components.FlashList
import com.github.capntrips.kernelflasher.ui.components.SlotCard
import com.github.capntrips.kernelflasher.ui.screens.slot.SlotViewModel

@ExperimentalMaterial3Api
@ExperimentalUnitApi
@Composable
fun ColumnScope.SlotBackupsContent(
  slotViewModel: SlotViewModel,
  backupsViewModel: BackupsViewModel,
  backupId: String?,
  navController: NavController
) {
  val context = LocalContext.current
  val slot = "slot${slotViewModel.slotSuffix}"
  val title = when (slotViewModel.slotSuffix) {
    "_a" -> R.string.slot_a
    "_b" -> R.string.slot_b
    else -> R.string.slot
  }
  SlotCard(
    title = stringResource(title),
    viewModel = slotViewModel,
    navController = navController,
    isSlotScreen = true,
    showDlkm = false
  )
  Spacer(Modifier.height(16.dp))
  BackupsContent(
    backupsViewModel, navController, backupId, slotViewModel.sha1,
    onView = { navController.navigate("$slot/backups/$it") }
  ) { backup ->
    if (!slotViewModel.isActive || backupId == null) return@BackupsContent
    if (backup.type == "raw") {
      OutlinedButton(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(4.dp),
        onClick = { navController.navigate("$slot/backups/$backupId/restore") }
      ) {
        Text(stringResource(R.string.restore))
      }
    } else if (backup.type == "ak3" && backup.filename != null) {
      OutlinedButton(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(4.dp),
        onClick = {
          slotViewModel.flashAk3(context, backupId, backup.filename)
          navController.navigate("$slot/backups/$backupId/flash/ak3") {
            popUpTo(slot)
          }
        }
      ) {
        Text(stringResource(R.string.flash))
      }
    }
  }
}

@Composable
fun RestoreContent(
  viewModel: BackupsViewModel,
  slotSuffix: String,
  backupId: String,
  navController: NavController
) {
  val context = LocalContext.current
  val backup = viewModel.backups[backupId] ?: return
  val partitions = remember(backup.hashes) {
    PartitionUtil.PartitionNames.filter { backup.hashes?.get(it) != null }
  }
  var selected by remember(backupId, partitions) {
    mutableStateOf(partitions.intersect(PartitionUtil.AvailablePartitions))
  }

  DataCard(stringResource(R.string.restore))
  Spacer(Modifier.height(5.dp))
  if (backup.hashes == null) {
    Text(
      stringResource(R.string.partition_selection_unavailable),
      modifier = Modifier.fillMaxWidth(),
      textAlign = TextAlign.Center,
      fontStyle = FontStyle.Italic
    )
    Spacer(Modifier.height(5.dp))
  } else {
    val disabledColor = ButtonDefaults.buttonColors(Color.Transparent, MaterialTheme.colorScheme.onSurface)
    for (name in partitions) {
      val checked = name in selected
      OutlinedButton(
        modifier = Modifier.fillMaxWidth().alpha(if (checked) 1.0f else 0.5f),
        shape = RoundedCornerShape(4.dp),
        colors = if (checked) ButtonDefaults.outlinedButtonColors() else disabledColor,
        enabled = name in PartitionUtil.AvailablePartitions,
        onClick = { selected = if (checked) selected - name else selected + name }
      ) {
        Box(Modifier.fillMaxWidth()) {
          Checkbox(checked, null, Modifier.align(Alignment.CenterStart).offset(x = -(16.dp)))
          Text(name, Modifier.align(Alignment.Center))
        }
      }
    }
  }
  OutlinedButton(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(4.dp),
    onClick = {
      viewModel.restore(context, slotSuffix, backupId, selected)
      navController.navigate("slot$slotSuffix/backups/$backupId/restore/restore") {
        popUpTo("slot$slotSuffix")
      }
    },
    enabled = backup.hashes == null ||
      (selected.isNotEmpty() && PartitionUtil.AvailablePartitions.containsAll(partitions))
  ) {
    Text(stringResource(R.string.restore))
  }
}

@ExperimentalMaterial3Api
@ExperimentalUnitApi
@Composable
fun ColumnScope.RestoreOutput(viewModel: BackupsViewModel, navController: NavController) {
  FlashList(stringResource(R.string.restore), viewModel.restoreOutput) {
    AnimatedVisibility(!viewModel.isRefreshing && viewModel.wasRestored) {
      Column {
        OutlinedButton(
          modifier = Modifier.fillMaxWidth(),
          shape = RoundedCornerShape(4.dp),
          onClick = { navController.navigate("reboot") }
        ) {
          Text(stringResource(R.string.reboot))
        }
      }
    }
  }
}
