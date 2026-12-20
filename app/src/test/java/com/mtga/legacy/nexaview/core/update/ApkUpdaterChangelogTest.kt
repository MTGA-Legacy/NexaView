package com.mtga.legacy.nexaview.core.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ApkUpdaterChangelogTest {
    @Test
    fun parseChangelog_should_use_first_version_section() {
        val update =
            ApkUpdater.parseChangelog(
                """
                # CHANGELOG

                ## 0.2.0 - 2026-05-01

                ### 修复

                - 修复启动检查。

                ## 0.1.9

                - 旧版本内容。
                """.trimIndent(),
            )

        assertEquals("0.2.0", update.versionName)
        assertTrue(update.changelog.contains("修复启动检查"))
        assertFalse(update.changelog.contains("旧版本内容"))
    }

    @Test
    fun parseChangelog_should_accept_bracketed_v_prefix() {
        val update =
            ApkUpdater.parseChangelog(
                """
                # CHANGELOG

                ## [v0.3.1]

                - 新版本。
                """.trimIndent(),
            )

        assertEquals("0.3.1", update.versionName)
        assertTrue(update.changelog.contains("新版本"))
    }

    @Test
    fun testUpdate_should_display_commit_and_compare_build_code() {
        val update =
            ApkUpdater.RemoteUpdate(
                versionName = "0.1.29-api19-test.38-2a535ab",
                changelog = "测试构建",
                channel = ApkUpdater.UpdateChannel.TEST,
                versionCode = 1029038,
                testBuildNumber = 38,
                commit = "2a535abab75bcb3440fb29b113b838817074db83",
            )

        assertEquals("0.1.29-api19-test.38-2a535ab", update.versionName)
        assertEquals("2a535abab75bcb3440fb29b113b838817074db83", update.commit)
        assertEquals("0.1.29-api19-test.38-2a535ab（测试构建 #38 · 2a535ab）", update.displayVersionName)
        assertTrue(ApkUpdater.isRemoteNewer(update, "0.1.29-api19-kitkat", 1029037))
        assertFalse(ApkUpdater.isRemoteNewer(update, "0.1.29-api19-kitkat", 1029038))
    }

    @Test
    fun selectNewestUpdate_should_ignore_release_api_order() {
        val older =
            ApkUpdater.RemoteUpdate(
                versionName = "0.1.30-commit.589-e15c8e5",
                changelog = "旧测试构建",
                channel = ApkUpdater.UpdateChannel.TEST,
                versionCode = 1030589,
                testBuildNumber = 589,
                commit = "e15c8e50e8e3a0fa443d4bb935dbb38d3741a0ba",
            )
        val newest =
            ApkUpdater.RemoteUpdate(
                versionName = "0.1.30-commit.590-4531f4b",
                changelog = "最新测试构建",
                channel = ApkUpdater.UpdateChannel.TEST,
                versionCode = 1030590,
                testBuildNumber = 590,
                commit = "4531f4b",
            )

        val selected = ApkUpdater.selectNewestUpdate(listOf(older, newest))

        assertEquals(newest, selected)
    }

    @Test
    fun selectNewestUpdate_should_use_build_number_when_version_code_matches() {
        val earlier =
            ApkUpdater.RemoteUpdate(
                versionName = "0.2.0",
                changelog = "早构建",
                channel = ApkUpdater.UpdateChannel.FORMAL,
                versionCode = 2000001,
                testBuildNumber = 41,
            )
        val later = earlier.copy(changelog = "晚构建", testBuildNumber = 42)

        assertEquals(later, ApkUpdater.selectNewestUpdate(listOf(earlier, later)))
    }
}
