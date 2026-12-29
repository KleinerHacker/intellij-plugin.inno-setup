/*
 * Copyright (c) KleinerHacker alias Pfeiffer C Soft 2026.
 * This work is licensed under the Apache License, Version 2.0.
 * You may not use this file except in compliance with the License.
 * You may obtain a copy of the License at:
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, this software is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and limitations.
 */

package org.pcsoft.intellij.plugin.inno_setup.preprocessor.language.feature.include

import org.pcsoft.intellij.plugin.inno_setup.preprocessor.test.IsTimedTestCase

/** Tests the purely textual network path rules of [IsNetworkPaths]. */
class IsNetworkPathsTest : IsTimedTestCase() {

    /** Windows accepts both separators and even a mixture of them, so none of the spellings may slip through. */
    fun testEverySeparatorMixtureIsANetworkPath() {
        listOf("\\\\server\\share\\a.iss", "//server/share/a.iss", "\\/server/share/a.iss", "/\\server\\share").forEach {
            assertTrue("$it is a network path", IsNetworkPaths.isNetworkPath(it))
        }
    }

    /** Relative paths, drive letters (which include mapped network drives) and Unix paths are ordinary local paths. */
    fun testLocalPathsAreNoNetworkPaths() {
        listOf("", "/", "a.iss", "sub\\a.iss", "..\\a.iss", "C:\\dir\\a.iss", "Z:/dir/a.iss", "/usr/a.iss", "\\dir\\a.iss")
            .forEach {
                assertFalse("'$it' is no network path", IsNetworkPaths.isNetworkPath(it))
                assertFalse("'$it' is never foreign", IsNetworkPaths.isForeign(it, "C:/project"))
            }
    }

    /** A local project has no share of its own, so every network path leaves the project. */
    fun testNetworkPathIsForeignForLocalProject() {
        assertTrue(IsNetworkPaths.isForeign("\\\\server\\share\\a.iss", "C:/project"))
        assertTrue(IsNetworkPaths.isForeign("\\\\server\\share\\a.iss", null))
    }

    /** A project opened from a share keeps access to it, regardless of letter case and separators. */
    fun testOwnShareIsNotForeign() {
        assertFalse(IsNetworkPaths.isForeign("\\\\SERVER\\Share\\lib\\a.iss", "//server/share/project"))
        assertFalse(IsNetworkPaths.isForeign("//server/share/project/../a.iss", "//server/share/project"))
    }

    /** Another server, another share of the same server and a mere name prefix are not the project's own share. */
    fun testOtherServerOrShareIsForeign() {
        val base = "//server/share/project"
        listOf("//evil/share/a.iss", "//server/other/a.iss", "//server2/share/a.iss", "//server/share2/a.iss", "//server")
            .forEach { assertTrue("$it is foreign", IsNetworkPaths.isForeign(it, base)) }
    }

    /** `..` must not be usable to climb out of the own share onto another one. */
    fun testClimbingAboveTheShareIsForeign() {
        val base = "//server/share/project"
        assertTrue(IsNetworkPaths.isForeign("//server/share/../other/a.iss", base))
        assertTrue(IsNetworkPaths.isForeign("//server/share/a/../../../../evil/share/a.iss", base))
        assertTrue(IsNetworkPaths.isForeign("//server/../evil/a.iss", base))
    }

    /** Device paths can address any share (`\\?\UNC\…`) and are therefore foreign for every project. */
    fun testDevicePathsAreAlwaysForeign() {
        listOf("\\\\?\\UNC\\server\\share\\a.iss", "\\\\.\\pipe\\name").forEach {
            assertTrue("$it is foreign", IsNetworkPaths.isForeign(it, "//server/share/project"))
            assertTrue("$it is foreign even for itself", IsNetworkPaths.isForeign(it, it))
        }
    }

    /** A project inside a WSL distribution is opened through `\\wsl.localhost\` and must keep working. */
    fun testWslProjectKeepsAccessToItsDistribution() {
        val base = "//wsl.localhost/Ubuntu/home/me/project"
        assertFalse(IsNetworkPaths.isForeign("\\\\wsl.localhost\\Ubuntu\\home\\me\\lib\\a.iss", base))
        assertTrue(IsNetworkPaths.isForeign("\\\\evil\\share\\a.iss", base))
    }

    /** Only the combination of a foreign network path and an untrusted project is blocked. */
    fun testBlockedOnlyWithoutTrust() {
        assertTrue(IsNetworkPaths.isBlocked("//evil/share/a.iss", "C:/project", trusted = false))
        assertFalse(IsNetworkPaths.isBlocked("//evil/share/a.iss", "C:/project", trusted = true))
        assertFalse(IsNetworkPaths.isBlocked("a.iss", "C:/project", trusted = false))
        assertFalse(IsNetworkPaths.isBlocked("//server/share/a.iss", "//server/share/project", trusted = false))
    }
}
