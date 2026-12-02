package dev.vela.vpn

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.util.LruCache
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.*
import org.json.JSONObject
import java.util.concurrent.Executors
import kotlin.math.roundToInt

class MainActivity : Activity() {
    private lateinit var store: Storage
    private lateinit var page: LinearLayout
    private var screen = "home"
    private var message = ""
    private var error = false
    private var busy = false
    private var consentDenied = false
    private val worker = Executors.newSingleThreadExecutor()
    private val refresh: () -> Unit = { if (screen == "home") render() }
    private var draftDomain = ""
    private var draftSubdomains = false
    private var search = ""
    private val ink get() = getColor(R.color.ink)
    private val secondary get() = getColor(R.color.secondary)
    private val panelText get() = getColor(R.color.panel_ink)
    private val panelHint get() = getColor(R.color.panel_secondary)
    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Storage(this)
        screen = savedInstanceState?.getString("screen") ?: "home"
        draftDomain = savedInstanceState?.getString("domain") ?: ""
        draftSubdomains = savedInstanceState?.getBoolean("subdomains") ?: false
        search = savedInstanceState?.getString("search") ?: ""
        if (Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false)
    }
    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putString("screen", screen); out.putString("domain", draftDomain)
        out.putBoolean("subdomains", draftSubdomains); out.putString("search", search)
    }
    override fun onResume() { super.onResume(); Connection.listeners.add(refresh); render() }
    override fun onPause() { Connection.listeners.remove(refresh); super.onPause() }
    override fun onDestroy() { worker.shutdown(); super.onDestroy() }
    @Deprecated("Native back navigation")
    override fun onBackPressed() {
        if (screen != "home") go("home") else super.onBackPressed()
    }
    private var backHandler: android.window.OnBackInvokedCallback? = null
    private fun configureBack() {
        if (Build.VERSION.SDK_INT < 33) return
        backHandler?.let { onBackInvokedDispatcher.unregisterOnBackInvokedCallback(it) }
        backHandler = if (screen == "home") null else android.window.OnBackInvokedCallback { go("home") }
        backHandler?.let { onBackInvokedDispatcher.registerOnBackInvokedCallback(
            android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, it) }
    }
    private fun go(next: String) {
        screen = next; message = ""; error = false
        if (next == "apps") search = ""
        render()
    }
    private fun shape(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(radius).toFloat()
    }
    private fun hit(fill: Int, radius: Int) = RippleDrawable(
        ColorStateList.valueOf(0x24718580), shape(fill, radius), shape(Color.WHITE, radius))
    private fun View.pad(left: Int, top: Int = left, right: Int = left, bottom: Int = top) =
        setPadding(dp(left), dp(top), dp(right), dp(bottom))
    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun row() = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
    private fun LinearLayout.gap(value: Int) = addView(Space(this@MainActivity), 1, dp(value))
    private fun label(text: String, size: Int, color: Int = ink, medium: Boolean = false) = TextView(this).apply {
        this.text = text; textSize = size.toFloat(); setTextColor(color)
        typeface = Typeface.create(if (medium) "sans-serif-medium" else "sans-serif", Typeface.NORMAL)
    }
    private fun icon(drawable: Int, color: Int) = ImageView(this).apply {
        setImageResource(drawable); setColorFilter(color); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private fun button(title: String, primary: Boolean = false, onClick: () -> Unit) = Button(this).apply {
        text = title; isAllCaps = false; textSize = 16f; minHeight = dp(52); minimumHeight = dp(52)
        setTextColor(if (primary) getColor(R.color.on_signal) else ink)
        background = hit(if (primary) getColor(R.color.signal) else getColor(R.color.surface), 16)
        stateListAnimator = null; pad(14, 8); setOnClickListener { onClick() }
    }
    private fun field(hint: String) = EditText(this).apply {
        isSingleLine = true; this.hint = hint; setTextColor(ink); setHintTextColor(secondary)
        textSize = 16f; pad(14, 10); minHeight = dp(52)
        background = shape(getColor(R.color.surface), 12).also { it.setStroke(dp(1), getColor(R.color.outline)) }
    }
    private fun EditText.watch(change: (String) -> Unit) {
        addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) = change(s.toString())
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        })
    }
    private fun render() {
        configureBack()
        val frame = FrameLayout(this).apply { setBackgroundColor(getColor(R.color.canvas)) }
        val bounded = FrameLayout(this)
        val width = resources.displayMetrics.widthPixels.coerceAtMost(dp(600))
        frame.addView(bounded, FrameLayout.LayoutParams(width, -1, Gravity.CENTER_HORIZONTAL))
        if (Build.VERSION.SDK_INT >= 30) frame.setOnApplyWindowInsetsListener { v, insets ->
            val area = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
            v.setPadding(area.left, area.top, area.right, area.bottom); insets
        }
        page = column().apply { pad(20, 16, 20, 24); isFocusableInTouchMode = true }
        if (screen == "apps") bounded.addView(page)
        else bounded.addView(ScrollView(this).apply { isFillViewport = true; addView(page) })
        setContentView(frame)
        when (screen) {
            "apps" -> applications()
            "domains" -> domains()
            else -> home()
        }
    }
    private fun sectionTitle(title: String) = label(title, 22, ink, true).apply { isAccessibilityHeading = true }
    private fun editorTitle(title: String, subtitle: String) {
        page.addView(ImageButton(this).apply {
            setImageResource(R.drawable.back); setColorFilter(ink); pad(12); background = hit(Color.TRANSPARENT, 24)
            contentDescription = "Back"; setOnClickListener { go("home") }
        }, dp(48), dp(48))
        page.gap(8)
        page.addView(label(title, 28, ink, true).apply { isAccessibilityHeading = true })
        page.gap(8); page.addView(label(subtitle, 16, secondary)); page.gap(16)
    }
    private fun notice(text: String, bad: Boolean = false): TextView =
        label(text, 14, if (bad) getColor(R.color.error) else secondary).apply {
            if (bad) { pad(12); background = shape(getColor(R.color.error_surface), 12) }
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
    private fun home() {
        page.addView(row().apply {
            addView(icon(R.drawable.sails, ink), dp(32), dp(32))
            addView(label("Vela VPN", 22, ink, true).apply { pad(8, 0) })
        })
        page.gap(20)
        val has = store.hasProfile
        val state = Connection.status
        val permission = has && VpnService.prepare(this) != null
        val phase = state.phase
        val title = when {
            !has -> "Set up your VPN"
            permission -> "VPN permission needed"
            else -> phase.title
        }
        val panel = column().apply { background = shape(getColor(R.color.panel), 24); pad(20) }
        page.addView(panel)
        val pending = phase == Phase.STARTING || phase == Phase.STOPPING
        val top = row()
        if (pending) top.addView(ProgressBar(this).apply { indeterminateTintList = ColorStateList.valueOf(panelText) }, dp(20), dp(20))
        else top.addView(icon(if (phase == Phase.ON) R.drawable.check else if (has) R.drawable.off else R.drawable.sails, panelHint), dp(22), dp(22))
        top.addView(label(if (has) "WireGuard profile" else "WireGuard", 14, panelHint).apply { pad(8, 0) })
        panel.addView(top); panel.gap(12)
        panel.addView(label(title, 36, panelText, true).apply {
            isAccessibilityHeading = true; accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        })
        val detail = when {
            !has -> "Import your existing .conf file to connect to your server."
            permission -> (if (consentDenied) "Android needs your permission to start the VPN." else "Allow Vela to create a VPN connection on this phone.") +
                if (store.ipv6) "" else " This profile blocks managed IPv6."
            state.detail.isNotEmpty() -> state.detail
            phase == Phase.OFF -> if (store.ipv6) "Ready for IPv4 and IPv6." else "IPv4 profile · managed IPv6 will be blocked."
            else -> ""
        }
        if (detail.isNotEmpty()) { panel.gap(8); panel.addView(label(detail, 16, panelHint)) }
        panel.gap(20)
        val action = when {
            busy -> "Importing…"
            !has -> "Import .conf file"
            permission -> "Allow VPN"
            pending -> title
            state.engaged -> "Disconnect"
            phase == Phase.ERROR -> "Retry"
            else -> "Connect"
        }
        panel.addView(button(action, true) {
            when {
                !has -> pick()
                state.engaged -> Connection.command(this, true)
                else -> connect()
            }
        }.apply { isEnabled = !pending && !busy; alpha = if (isEnabled) 1f else .7f })
        if (message.isNotEmpty()) { page.gap(12); page.addView(notice(message, error)) }
        page.gap(24); page.addView(sectionTitle("Exceptions")); page.gap(8)
        val group = column().apply { background = shape(getColor(R.color.surface), 16) }
        page.addView(group)
        fun exception(name: String, count: Int, glyph: Int, destination: String) {
            group.addView(row().apply {
                pad(16, 8); minimumHeight = dp(68); background = hit(Color.TRANSPARENT, 16)
                addView(icon(glyph, ink), dp(24), dp(24))
                addView(label(name, 16, ink, true).apply { pad(14, 0) }, LinearLayout.LayoutParams(0, -2, 1f))
                addView(label(count.toString(), 16, secondary).apply { pad(8, 0) })
                addView(icon(R.drawable.chevron, secondary), dp(18), dp(18))
                isFocusable = true; contentDescription = "$name, $count excluded"; setOnClickListener { go(destination) }
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
            })
        }
        exception("Applications", store.apps.size, R.drawable.grid, "apps")
        group.addView(View(this).apply { setBackgroundColor(getColor(R.color.divider)) }, -1, dp(1))
        exception("Domains", store.domains.size, R.drawable.globe, "domains")
        if (has && !state.engaged) { page.gap(8); page.addView(button("Replace profile") { pick() }.apply { isEnabled = !busy }) }
    }
    private fun pick() {
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE), 10)
    }
    private fun connect() {
        val intent = VpnService.prepare(this)
        if (intent != null) startActivityForResult(intent, 11) else { Connection.command(this); askNotifications() }
    }
    private fun askNotifications() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            !getPreferences(MODE_PRIVATE).getBoolean("asked", false)) {
            getPreferences(MODE_PRIVATE).edit().putBoolean("asked", true).apply()
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 12)
        }
    }
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 11) {
            consentDenied = resultCode != RESULT_OK
            if (!consentDenied && VpnService.prepare(this) == null) { Connection.command(this); askNotifications() }
            render(); return
        }
        val uri = data?.data ?: return
        if (requestCode != 10 || resultCode != RESULT_OK) return
        busy = true; message = ""; render()
        worker.execute {
            var result = "Profile imported."
            var failed = false
            try {
                val raw = contentResolver.openInputStream(uri)!!.use { input ->
                    val out = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(4096)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        if (out.size() + n > 65536) throw IllegalArgumentException("Profile exceeds 64 KiB.")
                        out.write(buffer, 0, n)
                    }
                    out.toByteArray()
                }
                try {
                    val info = JSONObject(Engine.inspect(raw))
                    if (info.has("error")) { result = info.getString("error"); failed = true }
                    else store.save(raw, info)
                } finally { raw.fill(0) }
            } catch (_: IllegalArgumentException) { result = "Select a .conf file no larger than 64 KiB."; failed = true }
            catch (_: Exception) { result = "Couldn’t read or securely save this file. Select it again."; failed = true }
            runOnUiThread { if (!isDestroyed) { busy = false; message = result; error = failed; render() } }
        }
    }
    private fun domains() {
        editorTitle("Excluded domains", "Recognized connections to these names go direct in every app. Changes apply on the next connection.")
        val input = field("ozon.by").apply { id = View.generateViewId(); setText(draftDomain); watch { draftDomain = it } }
        page.addView(label("Domain", 14, secondary, true).apply { labelFor = input.id }); page.gap(4); page.addView(input)
        val subs = CheckBox(this).apply { text = "Include subdomains"; textSize = 16f; minHeight = dp(48)
            isChecked = draftSubdomains; setOnCheckedChangeListener { _, checked -> draftSubdomains = checked } }
        page.addView(subs)
        page.addView(button("Add domain", primary = true) {
            val name = Rule.normalize(input.text.toString())
            if (name == null || store.domains.any { it.name == name }) {
                input.error = if (name == null) "Enter a domain such as ozon.by." else "This domain is already listed."
                input.requestFocus()
            } else {
                store.domains = store.domains + Rule(name, subs.isChecked)
                draftDomain = ""; draftSubdomains = false; render()
            }
        })
        page.gap(24)
        if (store.domains.isEmpty()) page.addView(sectionTitle("No excluded domains"))
        else store.domains.forEach { rule ->
            page.addView(row().apply {
                background = shape(getColor(R.color.surface), 16); pad(12, 8); minimumHeight = dp(64)
                addView(column().apply {
                    addView(label(rule.name, 16, ink, true)); addView(label(if (rule.subdomains) "Includes subdomains" else "Exact domain", 14, secondary))
                }, LinearLayout.LayoutParams(0, -2, 1f))
                addView(button("Remove") {
                    store.domains = store.domains.filterNot { it.name == rule.name }; render()
                }.apply { contentDescription = "Remove ${rule.name}" })
            }); page.gap(8)
        }
        page.gap(12)
        page.addView(notice("Encrypted DNS, hidden server names and IP-only connections can conceal a domain. Unidentified connections use the tunnel unless the app is excluded."))
    }
    private sealed interface AppRow
    private data class AppEntry(val name: String, val pkg: String) : AppRow {
        fun matches(query: String) = name.contains(query, ignoreCase = true) || pkg.contains(query, ignoreCase = true)
    }
    private data class AppCaption(val title: String, val heading: Boolean = false) : AppRow
    private val appOrder = compareBy<AppEntry, String>(String.CASE_INSENSITIVE_ORDER) { it.name }.thenBy { it.pkg }

    private fun applications() {
        editorTitle("Excluded applications", "All traffic from a checked app goes direct on the next connection. Android’s “Block connections without VPN” can block that access.")
        val filter = field("Search applications").apply {
            contentDescription = "Search applications"
            compoundDrawablePadding = dp(12)
            setText(search)
        }
        page.addView(filter); page.gap(12)
        val loading = notice("Loading applications…")
        page.addView(loading)
        var adapter: ApplicationsAdapter? = null
        filter.watch { search = it; adapter?.refresh() }

        val currentPage = page
        worker.execute {
            val installed = runCatching {
                packageManager.getInstalledApplications(0).filter { it.packageName != packageName &&
                    packageManager.checkPermission(Manifest.permission.INTERNET, it.packageName) == PackageManager.PERMISSION_GRANTED }
                    .map { AppEntry(it.loadLabel(packageManager).toString(), it.packageName) }.sortedWith(appOrder)
            }
            runOnUiThread {
                if (isDestroyed || page !== currentPage) return@runOnUiThread
                page.removeView(loading)
                if (installed.isFailure) page.addView(button("Retry loading applications") { render() })
                adapter = ApplicationsAdapter(installed.getOrDefault(emptyList()), filter)
                val list = ListView(this).apply { dividerHeight = 0; setBackgroundColor(getColor(R.color.surface)) }
                list.adapter = adapter
                page.addView(list, LinearLayout.LayoutParams(-1, 0, 1f))
            }
        }
    }

    private inner class ApplicationsAdapter(
        private val installed: List<AppEntry>,
        private val filter: EditText
    ) : BaseAdapter() {
        private val byPackage = installed.associateBy { it.pkg }
        private val icons = LruCache<String, Bitmap>(64)
        private var selected = store.apps
        private var rows = emptyList<AppRow>()
        init { refresh() }

        fun refresh() {
            val saved = selected.map { byPackage[it] ?: AppEntry(it, it) }.sortedWith(appOrder)
            val query = search.trim()
            val browsing = query.isEmpty()
            val others = installed.filter { it.pkg !in selected && it.matches(query) }
            val (firstGroup, secondGroup) = if (browsing) saved to others else {
                val (matchingSaved, remainingSaved) = saved.partition { it.matches(query) }
                (matchingSaved + others).sortedWith(appOrder) to remainingSaved
            }
            rows = buildList {
                add(AppCaption(if (browsing) "Currently excluded" else "Search results", heading = true))
                if (firstGroup.isEmpty()) {
                    add(AppCaption(if (browsing) "No excluded applications" else "No matching applications"))
                } else addAll(firstGroup)
                if (secondGroup.isNotEmpty()) {
                    add(AppCaption(if (browsing) "Other applications" else "Other excluded applications", heading = true))
                    addAll(secondGroup)
                }
            }
            bindIcon(filter, if (browsing) null else firstGroup.singleOrNull()?.pkg)
            notifyDataSetChanged()
        }

        override fun getCount() = rows.size
        override fun getItem(i: Int) = rows[i]
        override fun getItemId(i: Int) = i.toLong()
        override fun getViewTypeCount() = 2
        override fun getItemViewType(i: Int) = if (rows[i] is AppEntry) 1 else 0
        override fun areAllItemsEnabled() = false
        override fun isEnabled(position: Int) = rows[position] is AppEntry

        override fun getView(i: Int, convert: View?, parent: ViewGroup): View = when (val item = getItem(i)) {
            is AppCaption -> (if (item.heading) sectionTitle(item.title) else notice(item.title)).apply { pad(12, 8) }
            is AppEntry -> {
                val box = convert as? CheckBox ?: CheckBox(this@MainActivity).apply {
                    textSize = 15f; setTextColor(ink); pad(12, 8); minHeight = dp(64); compoundDrawablePadding = dp(12)
                }
                box.text = if (item.name == item.pkg) item.pkg else "${item.name}\n${item.pkg}"
                box.isChecked = item.pkg in selected
                box.setOnClickListener {
                    selected = if (box.isChecked) selected + item.pkg else selected - item.pkg
                    store.apps = selected
                    refresh()
                }
                bindIcon(box, item.pkg)
                box
            }
        }

        private fun bindIcon(view: TextView, pkg: String?) {
            if (view.tag == pkg) return
            view.tag = pkg
            if (pkg == null) {
                view.setCompoundDrawablesRelative(null, null, null, null)
                return
            }
            val size = dp(32)
            fun show(icon: Drawable) {
                icon.setBounds(0, 0, size, size)
                if (view === filter) view.setCompoundDrawablesRelative(icon, null, null, null)
                else view.setCompoundDrawablesRelative(null, null, icon, null)
            }
            icons.get(pkg)?.let { show(BitmapDrawable(resources, it)); return }
            show(packageManager.defaultActivityIcon)
            if (pkg !in byPackage) return
            worker.execute {
                val bitmap = icons.get(pkg) ?: runCatching {
                    val icon = packageManager.getApplicationIcon(pkg)
                    Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also {
                        icon.setBounds(0, 0, size, size)
                        icon.draw(Canvas(it))
                        icons.put(pkg, it)
                    }
                }.getOrNull()
                runOnUiThread {
                    if (!isDestroyed && view.tag == pkg && bitmap != null) show(BitmapDrawable(resources, bitmap))
                }
            }
        }
    }
}
