/*
 * Copyright (C) 2026 Luma-Play contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package com.lumaplay.desktop

import org.junit.Assert.assertThrows
import org.junit.Test
import java.security.MessageDigest

class MinecraftCatalogTest {
    @Test
    fun verifiesSha1AndRejectsTamperedBytes() {
        val content = "official artifact".toByteArray()
        val hash = MessageDigest.getInstance("SHA-1")
            .digest(content)
            .joinToString("") { "%02x".format(it) }

        verifySha1(content, hash, "test artifact")
        assertThrows(IllegalStateException::class.java) {
            verifySha1(content + byteArrayOf(1), hash, "test artifact")
        }
    }

    @Test
    fun rejectsMissingSha1() {
        assertThrows(IllegalArgumentException::class.java) {
            verifySha1(byteArrayOf(1), "", "test artifact")
        }
    }
}
