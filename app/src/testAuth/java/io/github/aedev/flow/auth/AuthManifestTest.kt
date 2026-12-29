package io.github.aedev.flow.auth

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.File

class AuthManifestTest {
    private fun componentNames(path: String): Set<String> =
        Regex("""android:name="([^"]+)"""").findAll(File(path).readText()).map { it.groupValues[1] }.toSet()

    @Test
    fun `the auth manifest declares everything the github manifest does`() {
        assertThat(
            componentNames("src/auth/AndroidManifest.xml"),
        ).containsAtLeastElementsIn(componentNames("src/github/AndroidManifest.xml"))
    }
}
