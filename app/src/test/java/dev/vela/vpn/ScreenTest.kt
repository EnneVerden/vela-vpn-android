package dev.vela.vpn

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.TextView
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w393dp-h852dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScreenTest {
    private fun all(view: View): Sequence<View> = sequence {
        yield(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) yieldAll(all(view.getChildAt(i)))
    }
    private fun tree(a: MainActivity) = all(a.window.decorView)
    private fun click(a: MainActivity, name: String) {
        tree(a).first { (it as? TextView)?.text == name || it.contentDescription?.startsWith("$name, ") == true }.performClick()
    }
    private fun capture(a: MainActivity, name: String) {
        shadowOf(Looper.getMainLooper()).idle()
        val root = a.window.decorView
        fun size(n: Int) = View.MeasureSpec.makeMeasureSpec(n, View.MeasureSpec.EXACTLY)
        root.measure(size(393), size(852)); root.layout(0,0,393,852)
        val bmp = Bitmap.createBitmap(393, 852, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bmp))
        val out = File("build/reports/screens/$name.png")
        out.parentFile!!.mkdirs()
        out.outputStream().use { assertTrue(bmp.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }
    private fun review(mode: String) {
        RuntimeEnvironment.setQualifiers("w393dp-h852dp-$mode-mdpi")
        val context = RuntimeEnvironment.getApplication()
        val pm = shadowOf(context.packageManager)
        val pkg = PackageInfo().apply {
            packageName = "dev.vela.fixture"
            applicationInfo = ApplicationInfo().also { it.packageName = packageName; it.nonLocalizedLabel = "Example browser" }
            requestedPermissions = arrayOf(android.Manifest.permission.INTERNET)
            requestedPermissionsFlags = intArrayOf(PackageInfo.REQUESTED_PERMISSION_GRANTED)
        }
        pm.installPackage(pkg)
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val a = controller.get()
        capture(a, "$mode-setup")
        assertTrue(tree(a).any { (it as? TextView)?.text == "Import .conf file" })
        click(a, "Domains")
        capture(a, "$mode-domains-empty")
        tree(a).filterIsInstance<EditText>().first().setText("https://invalid")
        click(a, "Add domain")
        assertNotNull(tree(a).filterIsInstance<EditText>().first().error)
        tree(a).filterIsInstance<EditText>().first().setText("Ozon.BY.")
        tree(a).filterIsInstance<CheckBox>().first().performClick()
        click(a, "Add domain")
        assertEquals(listOf(Rule("ozon.by", true)), Storage(a).domains)
        capture(a, "$mode-domains")
        a.onBackPressed()
        click(a, "Applications")
        val end = System.nanoTime() + 8_000_000_000
        while (!tree(a).any { it is android.widget.ListView } && System.nanoTime() < end) {
            Thread.sleep(25)
            shadowOf(Looper.getMainLooper()).idle()
        }
        capture(a,"$mode-applications")
        val checkbox = tree(a).filterIsInstance<CheckBox>().first { it.text.contains("dev.vela.fixture") }
        checkbox.performClick()
        assertTrue("dev.vela.fixture" in Storage(a).apps)
        a.onBackPressed()
        // Only a presence marker for the disconnected home rendering.
        context.getSharedPreferences("vela", Context.MODE_PRIVATE).edit().putString("profile","fixture").commit()
        controller.pause().resume()
        capture(a, "$mode-permission")
        org.robolectric.shadows.ShadowVpnService.setPrepareResult(null)
        controller.pause().resume()
        capture(a, "$mode-home")
        Connection.publish(a, Status(Phase.ON,"WireGuard interface is running."))
        capture(a,"$mode-active")
        assertTrue(tree(a).any { (it as? TextView)?.text == "VPN active" })
        Connection.publish(a, Status(Phase.STARTING))
        capture(a,"$mode-connecting")
        Connection.publish(a, Status(Phase.ERROR, "Check the profile and try again."))
        capture(a,"$mode-error")
        Connection.publish(a, Status())
        controller.pause().stop().destroy()
    }
    @Test fun lightScreens() = review("notnight")
    @Test fun darkScreens() = review("night")
    @Test fun largeTypeAndLongRule() {
        RuntimeEnvironment.setFontScale(2f)
        val a = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            val activity = a.get()
            val name = "a".repeat(55) + ".example.org"
            Storage(activity).domains = listOf(Rule(name, true))
            click(activity, "Domains")
            capture(activity, "large-type-domain")
            val title = tree(activity).filterIsInstance<TextView>().first { it.text == name }
            assertTrue(title.lineCount > 1)
            assertTrue(title.layout.getEllipsisCount(title.lineCount - 1) == 0)
        } finally {
            a.pause().stop().destroy()
            RuntimeEnvironment.setFontScale(1f)
        }
    }
    @Test fun domainNormalization() {
        assertEquals("xn--bcher-kva.example", Rule.normalize("bücher.example."))
        listOf("127.0.0.1","*.example.com","http://example.com","example..com").forEach { assertNull(Rule.normalize(it)) }
    }
}
