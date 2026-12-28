package com.privacy.whatsappdecryptor.core.inventory

import kotlinx.coroutines.sync.Mutex

object InventoryLock {
    val mutex = Mutex()
}
