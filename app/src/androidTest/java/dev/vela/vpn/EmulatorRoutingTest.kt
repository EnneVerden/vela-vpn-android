package dev.vela.vpn

import android.app.Activity
import android.app.Instrumentation
import android.content.ContentValues
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.provider.MediaStore
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EmulatorRoutingTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private fun shell(command: String) = ParcelFileDescriptor.AutoCloseInputStream(
        instrumentation.uiAutomation.executeShellCommand(command)).bufferedReader().use { it.readText() }
    private fun until(description: String, condition: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 300000
        while (!condition()) {
            if (SystemClock.elapsedRealtime() > deadline) throw AssertionError("$description; local state ${Connection.status}")
            SystemClock.sleep(250)
        }
    }
    private fun views(v: View): Sequence<View> = sequence {
        yield(v)
        if (v is ViewGroup) for (i in 0 until v.childCount) yieldAll(views(v.getChildAt(i)))
    }
    @Test fun profileConnectAndSplitRoutes() {
        val args = InstrumentationRegistry.getArguments()
        val ip = args.getString("reporter").orEmpty()
        val port = args.getString("port")?.toIntOrNull()
        assumeTrue("requires the explicitly selected disposable emulator lab",
            args.getString("velaLab") == "true" && Build.VERSION.SDK_INT >= 31 &&
                (Build.FINGERPRINT.contains("generic") || Build.MODEL.contains("SDK")))
        require(ip.matches(Regex("[0-9.]+")) && port != null && port in 1..65535)
        val app = instrumentation.targetContext
        val store = Storage(app)
        check(!store.hasProfile) { "Use a fresh disposable emulator install for this scenario." }
        val raw = shell("cat /data/local/tmp/Vela-lab.conf").toByteArray()
        val uri = app.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, "Vela instrumentation fixture.conf")
            put(MediaStore.Downloads.MIME_TYPE, "application/octet-stream")
        })!!
        app.contentResolver.openOutputStream(uri)!!.use { it.write(raw) }
        raw.fill(0)
        val a = instrumentation.startActivitySync(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
        fun onUi(f: () -> Unit) = instrumentation.runOnMainSync(f)
        fun find(f: (View) -> Boolean) = views(a.window.decorView).first(f)
        fun click(name: String) = onUi {
            find { (it as? TextView)?.text == name || it.contentDescription?.startsWith("$name, ") == true }.performClick()
        }
        fun probe(host: String): String {
            val result = app.contentResolver.call(android.net.Uri.parse("content://dev.vela.vpn.test.source"),
                "probe", host, android.os.Bundle().apply { putInt("port", port) })!!
            assertNotEquals("Probe must run under a separate app UID", android.os.Process.myUid(), result.getInt("uid"))
            val source = result.getString("source")!!
            android.util.Log.i("VelaLab", "$host reported $source")
            return source
        }
        try {
            assertEquals("Direct source before VPN", "127.0.0.1", probe("ozon.by"))
            // Exercise the file URI grant/result handler while replacing only the external picker.
            val filter = IntentFilter(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                addDataType("*/*")
            }
            val monitor = instrumentation.addMonitor(filter,
                Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().setData(uri)), true)
            click("Import .conf file")
            assertEquals("External picker was intercepted", 1, monitor.hits)
            until("import") { store.hasProfile }
            instrumentation.removeMonitor(monitor)
            click("Domains")
            onUi {
                (find { it is EditText } as EditText).setText("ozon.by")
                find { it is CheckBox }.performClick()
            }
            click("Add domain")
            onUi { a.onBackPressed() }
            // The disposable device's VPN consent is granted before this test.
            click("Connect")
            until("VPN start") { Connection.status.phase == Phase.ON }
            assertEquals("127.0.0.1", probe("img.ozon.by"))
            assertEquals("127.0.0.2", probe("fakeozon.by"))
            assertEquals("127.0.0.2", probe(ip))
            click("Disconnect")
            until("stop") { Connection.status.phase == Phase.OFF }
            click("Applications")
            until("application rows") {
                var ready = false
                onUi { ready = views(a.window.decorView).any { it is android.widget.ListView } }
                ready
            }
            onUi { (find { it is EditText } as EditText).setText("dev.vela.vpn.test") }
            until("probe package") {
                var checked = false
                onUi {
                    val box = views(a.window.decorView).filterIsInstance<CheckBox>().firstOrNull { it.text.contains("dev.vela.vpn.test") }
                    if (box != null) { box.performClick(); checked = true }
                }
                checked
            }
            onUi { a.onBackPressed() }
            click("Connect")
            until("VPN with excluded app") { Connection.status.phase == Phase.ON }
            assertEquals("127.0.0.1", probe("fakeozon.by"))
            click("Disconnect")
            until("final stop") { Connection.status.phase == Phase.OFF }
        } finally {
            if (Connection.status.engaged) Connection.command(app, true)
            app.contentResolver.delete(uri, null, null)
            onUi { a.finish() }
        }
    }
}
