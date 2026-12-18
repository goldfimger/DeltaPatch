package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.DeltaPreferences
import com.example.ui.components.DeltaCard
import com.example.ui.theme.JetBrainsMonoFontFamily

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GitHubCiScreen(
    preferences: DeltaPreferences,
    onUpdateCiOptions: (signing: Boolean, deltaStep: Boolean, unitTests: Boolean, autoRelease: Boolean) -> Unit
) {
    val context = LocalContext.current
    var copiedNotice by remember { mutableStateOf(false) }

    val yamlScript = remember(
        preferences.ciIncludeSigning,
        preferences.ciIncludeDeltaStep,
        preferences.ciIncludeUnitTests,
        preferences.ciAutoReleaseOnTag
    ) {
        buildLatestGitHubWorkflowYaml(
            includeSigning = preferences.ciIncludeSigning,
            includeDeltaMeta = preferences.ciIncludeDeltaStep,
            includeTests = preferences.ciIncludeUnitTests,
            includeTagRelease = preferences.ciAutoReleaseOnTag
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text(
                text = "GitHub Actions CI/CD Terbaru",
                style = MaterialTheme.typography.headlineMedium
            )
            Text(
                text = "Workflow .github/workflows/android-ci.yml sudah otomatis tersedia di repositori ini. Anda juga bisa menyesuaikan & menyalinnya di sini.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        item {
            DeltaCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Code, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(8.dp))
                    Text("Opsi Build GitHub Actions (JDK 21 • v4)", style = MaterialTheme.typography.titleMedium)
                }
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = preferences.ciIncludeUnitTests,
                        onClick = {
                            onUpdateCiOptions(
                                preferences.ciIncludeSigning,
                                preferences.ciIncludeDeltaStep,
                                !preferences.ciIncludeUnitTests,
                                preferences.ciAutoReleaseOnTag
                            )
                        },
                        label = { Text("Unit & Robolectric Test") },
                        modifier = Modifier.testTag("ci_tests_chip")
                    )
                    FilterChip(
                        selected = preferences.ciIncludeSigning,
                        onClick = {
                            onUpdateCiOptions(
                                !preferences.ciIncludeSigning,
                                preferences.ciIncludeDeltaStep,
                                preferences.ciIncludeUnitTests,
                                preferences.ciAutoReleaseOnTag
                            )
                        },
                        label = { Text("Signed Release APK") },
                        modifier = Modifier.testTag("ci_signing_chip")
                    )
                    FilterChip(
                        selected = preferences.ciIncludeDeltaStep,
                        onClick = {
                            onUpdateCiOptions(
                                preferences.ciIncludeSigning,
                                !preferences.ciIncludeDeltaStep,
                                preferences.ciIncludeUnitTests,
                                preferences.ciAutoReleaseOnTag
                            )
                        },
                        label = { Text("SHA256SUMS & Delta Meta") },
                        modifier = Modifier.testTag("ci_delta_chip")
                    )
                    FilterChip(
                        selected = preferences.ciAutoReleaseOnTag,
                        onClick = {
                            onUpdateCiOptions(
                                preferences.ciIncludeSigning,
                                preferences.ciIncludeDeltaStep,
                                preferences.ciIncludeUnitTests,
                                !preferences.ciAutoReleaseOnTag
                            )
                        },
                        label = { Text("Auto GitHub Release (v*)") },
                        modifier = Modifier.testTag("ci_release_chip")
                    )
                }

                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("android-ci.yml", yamlScript))
                            copiedNotice = true
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("copy_yaml_button")
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (copiedNotice) "Tersalin!" else "Salin YAML")
                    }
                    OutlinedButton(
                        onClick = {
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, ".github/workflows/android-ci.yml")
                                putExtra(Intent.EXTRA_TEXT, yamlScript)
                            }
                            context.startActivity(Intent.createChooser(shareIntent, "Bagikan Skrip GitHub Actions"))
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("share_yaml_button")
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Bagikan")
                    }
                }
            }
        }

        item {
            DeltaCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Key, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                    Spacer(Modifier.width(8.dp))
                    Text("GitHub Repository Secrets", style = MaterialTheme.typography.titleMedium)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "• ANDROID_KEYSTORE_B64: base64 dari file keystore upload (.jks)\n" +
                        "• STORE_PASSWORD & KEY_PASSWORD: sandi keystore & key alias 'upload'\n" +
                        "• GOOGLE_SERVICES_JSON_B64: base64 dari app/google-services.json",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = yamlScript,
                    fontFamily = JetBrainsMonoFontFamily,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Normal,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .horizontalScroll(rememberScrollState())
                        .padding(14.dp)
                )
            }
        }
    }
}

private fun buildLatestGitHubWorkflowYaml(
    includeSigning: Boolean,
    includeDeltaMeta: Boolean,
    includeTests: Boolean,
    includeTagRelease: Boolean
): String = buildString {
    appendLine("name: Android CI & Delta Release")
    appendLine()
    appendLine("on:")
    appendLine("  push:")
    appendLine("    branches: [ main, master ]")
    if (includeTagRelease) {
        appendLine("    tags: [ 'v*' ]")
    }
    appendLine("  pull_request:")
    appendLine("    branches: [ main, master ]")
    appendLine("  workflow_dispatch:")
    appendLine()
    appendLine("permissions:")
    appendLine("  contents: write")
    appendLine()
    appendLine("jobs:")
    appendLine("  verify_and_build:")
    appendLine("    runs-on: ubuntu-latest")
    appendLine("    timeout-minutes: 25")
    appendLine("    steps:")
    appendLine("      - name: Checkout repository")
    appendLine("        uses: actions/checkout@v4")
    appendLine("        with:")
    appendLine("          fetch-depth: 0")
    appendLine()
    appendLine("      - name: Set up JDK 21 (Temurin)")
    appendLine("        uses: actions/setup-java@v4")
    appendLine("        with:")
    appendLine("          distribution: 'temurin'")
    appendLine("          java-version: '21'")
    appendLine()
    appendLine("      - name: Accept Android SDK Licenses")
    appendLine("        run: yes | \"\$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager\" --licenses > /dev/null 2>&1 || true")
    appendLine()
    appendLine("      - name: Setup Gradle & Cache")
    appendLine("        uses: gradle/actions/setup-gradle@v4")
    appendLine("        with:")
    appendLine("          gradle-version: '9.3.1'")
    appendLine("          cache-read-only: \${{ github.event_name == 'pull_request' }}")
    appendLine()
    appendLine("      - name: Decode or stub google-services.json")
    appendLine("        env:")
    appendLine("          GOOGLE_SERVICES_JSON_B64: \${{ secrets.GOOGLE_SERVICES_JSON_B64 }}")
    appendLine("        run: |")
    appendLine("          if [ -n \"\$GOOGLE_SERVICES_JSON_B64\" ]; then")
    appendLine("            echo \"\$GOOGLE_SERVICES_JSON_B64\" | base64 -d > app/google-services.json")
    appendLine("          elif [ ! -f app/google-services.json ]; then")
    appendLine("            printf '%s\\n' '{\"project_info\":{\"project_number\":\"000000000000\",\"project_id\":\"ci-placeholder\"},\"client\":[{\"client_info\":{\"mobilesdk_app_id\":\"1:000000000000:android:0000000000000000\",\"android_client_info\":{\"package_name\":\"com.aistudio.deltapatch.kxpzqm\"}},\"oauth_client\":[{\"client_id\":\"000000000000-ciplaceholder.apps.googleusercontent.com\",\"client_type\":3}],\"api_key\":[{\"current_key\":\"CI_PLACEHOLDER_KEY\"}]}],\"configuration_version\":\"1\"}' > app/google-services.json")
    appendLine("          fi")
    appendLine()
    appendLine("      - name: Ensure CI debug keystore exists")
    appendLine("        run: |")
    appendLine("          if [ ! -f debug.keystore ]; then")
    appendLine("            keytool -genkeypair -v -keystore debug.keystore -storepass android -alias androiddebugkey -keypass android -keyalg RSA -keysize 2048 -validity 10000 -dname \"CN=Android Debug,O=Android,C=US\"")
    appendLine("          fi")
    appendLine()
    appendLine("      - name: Ensure Gradle wrapper exists and is executable")
    appendLine("        run: |")
    appendLine("          if [ ! -f ./gradlew ]; then")
    appendLine("            gradle wrapper --gradle-version 9.3.1")
    appendLine("          fi")
    appendLine("          chmod +x ./gradlew")
    appendLine()
    if (includeTests) {
        appendLine("      - name: Run Unit & Robolectric Tests")
        appendLine("        run: ./gradlew :app:testDebugUnitTest --no-daemon")
        appendLine()
    }
    appendLine("      - name: Build Debug APK")
    appendLine("        run: ./gradlew :app:assembleDebug --no-daemon")
    appendLine()
    if (includeSigning) {
        appendLine("      - name: Decode Release Keystore")
        appendLine("        id: keystore")
        appendLine("        env:")
        appendLine("          ANDROID_KEYSTORE_B64: \${{ secrets.ANDROID_KEYSTORE_B64 }}")
        appendLine("        run: |")
        appendLine("          if [ -n \"\$ANDROID_KEYSTORE_B64\" ]; then")
        appendLine("            echo \"\$ANDROID_KEYSTORE_B64\" | base64 -d > my-upload-key.jks")
        appendLine("            echo \"has_keystore=true\" >> \"\$GITHUB_OUTPUT\"")
        appendLine("          else")
        appendLine("            echo \"has_keystore=false\" >> \"\$GITHUB_OUTPUT\"")
        appendLine("          fi")
        appendLine()
        appendLine("      - name: Build Signed Release APK")
        appendLine("        if: steps.keystore.outputs.has_keystore == 'true'")
        appendLine("        env:")
        appendLine("          KEYSTORE_PATH: \${{ github.workspace }}/my-upload-key.jks")
        appendLine("          STORE_PASSWORD: \${{ secrets.STORE_PASSWORD }}")
        appendLine("          KEY_PASSWORD: \${{ secrets.KEY_PASSWORD }}")
        appendLine("        run: ./gradlew :app:assembleRelease --no-daemon")
        appendLine()
    }
    if (includeDeltaMeta) {
        appendLine("      - name: Collect APKs & SHA-256 Checksums")
        appendLine("        if: always()")
        appendLine("        run: |")
        appendLine("          mkdir -p dist")
        appendLine("          find app/build/outputs/apk -name \"*.apk\" -exec cp {} dist/ \\; || true")
        appendLine("          if ls dist/*.apk 1> /dev/null 2>&1; then")
        appendLine("            (cd dist && sha256sum *.apk > SHA256SUMS.txt)")
        appendLine("          fi")
        appendLine()
    }
    appendLine("      - name: Upload Build Artifacts")
    appendLine("        uses: actions/upload-artifact@v4")
    appendLine("        with:")
    appendLine("          name: deltapatch-apks-\${{ github.run_number }}")
    appendLine("          path: ${if (includeDeltaMeta) "dist/" else "app/build/outputs/apk/"}")
    appendLine("          retention-days: 14")
    appendLine("          if-no-files-found: ignore")
    if (includeTagRelease) {
        appendLine()
        appendLine("      - name: Publish GitHub Release on Tag")
        appendLine("        if: startsWith(github.ref, 'refs/tags/v')")
        appendLine("        uses: softprops/action-gh-release@v2")
        appendLine("        with:")
        appendLine("          files: ${if (includeDeltaMeta) "dist/*" else "app/build/outputs/apk/**/*.apk"}")
        appendLine("          generate_release_notes: true")
    }
}
