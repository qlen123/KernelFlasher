package com.github.capntrips.kernelflasher.common

import com.github.capntrips.kernelflasher.common.types.backups.Backup
import com.github.capntrips.kernelflasher.common.types.partitions.Partitions
import com.topjohnwu.superuser.nio.FileSystemManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException

class BackupStoreTest {
  @get:Rule val temp = TemporaryFolder()
  private lateinit var store: BackupStore

  @Before
  fun setUp() {
    store = BackupStore(FileSystemManager.getLocal().getFile(temp.root.path))
  }

  @Test
  fun refreshLoadsLegacyMetadataAndDropsRemovedBackups() {
    val legacy = temp.newFolder("legacy")
    legacy.resolve("backup.json").writeText(
      """{"name":"original","type":"raw","kernelVersion":"5.10","bootSha1":"abcd"}"""
    )
    temp.newFolder("broken").resolve("backup.json").writeText("{")
    temp.newFolder("partial").resolve("backup.json.tmp").writeText("{}")

    store.refresh()
    assertEquals(mapOf("legacy" to Backup("original", "raw", "5.10", "abcd")), store.backups)
    legacy.deleteRecursively()
    store.refresh()
    assertTrue(store.backups.isEmpty())
  }

  @Test
  fun rawBackupSurvivesReloadAndDeletion() {
    val backup = store.create { directory ->
      directory.getChildFile("boot.img").writeText("image")
      Backup(
        directory.name, "raw", "6.1", "abcd",
        hashes = Partitions(boot = "hash"),
        hashAlgorithm = "SHA-256"
      )
    }
    store.refresh()
    assertEquals(backup, store.backups[backup.name])
    store.delete(backup.name)
    assertTrue(store.backups.isEmpty())
    assertFalse(temp.root.resolve(backup.name).exists())
  }

  @Test
  fun interruptedCopyLeavesNoBackupAndCanBeRetried() {
    assertThrows(IOException::class.java) {
      store.create { directory ->
        directory.getChildFile("ak3.zip").writeText("partial")
        assertFalse(directory.getChildFile("backup.json").exists())
        throw IOException("Interrupted copy")
      }
    }
    assertTrue(temp.root.listFiles()!!.isEmpty())
    assertTrue(store.backups.isEmpty())

    val backup = store.create { directory ->
      directory.getChildFile("ak3.zip").writeText("complete")
      Backup(directory.name, "ak3", "6.1", filename = "ak3.zip")
    }
    store.refresh()
    assertEquals(backup, store.backups[backup.name])
    assertEquals("complete", store.directory(backup.name).getChildFile("ak3.zip").readText())
  }
}
