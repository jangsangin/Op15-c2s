package dev.leseraphim.mochiglass

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowInsets
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {
    private lateinit var settings: Settings
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = Settings.local(this)
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(24), dp(16), dp(32))
        }
        page.addView(text(getString(R.string.app_name), 30f, R.color.label, Typeface.BOLD).apply { setPadding(dp(8), 0, 0, dp(4)) })
        status = text("", 14f, R.color.secondary).apply { setPadding(dp(8), 0, dp(8), dp(4)) }
        page.addView(status)
        if (runCatching { packageManager.getPackageInfo("io.github.sultlus.colorglass", 0) }.isSuccess) {
            page.addView(text(getString(R.string.colorglass_note), 14f, R.color.accent).apply { setPadding(dp(8), dp(4), dp(8), 0) })
        }

        section(page, R.string.section_glass) {
            toggle(it, R.string.glass, settings.glass) { on -> save(settings.copy(glass = on)) }
            toneRow(it)
            slider(it, R.string.strength, 100, settings.strength, { "$it%" }) { value -> save(settings.copy(strength = value)) }
            slider(it, R.string.thickness, 100, settings.thickness, { "$it%" }) { value -> save(settings.copy(thickness = value)) }
            slider(it, R.string.radius, Settings.MAX_RADIUS, settings.radius, { if (it == 0) "기본" else "${it}dp" }) { value ->
                save(settings.copy(radius = value))
            }
        }
        section(page, R.string.section_touch) {
            toggle(it, R.string.glow, settings.glow) { on -> save(settings.copy(glow = on)) }
            toggle(it, R.string.press, settings.press) { on -> save(settings.copy(press = on)) }
        }
        section(page, R.string.section_tools) {
            action(it, R.string.restart, ::confirmRestart)
            action(it, R.string.log_export, ::exportLog)
            action(it, R.string.log_clear) {
                LogProvider.clear(this)
                toast(R.string.log_cleared)
            }
        }

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
            addView(page, MATCH_PARENT, WRAP_CONTENT)
            setOnApplyWindowInsetsListener { view, insets ->
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                insets
            }
        }
        setContentView(scroll)
    }

    override fun onStart() {
        super.onStart()
        MochiApp.onChanged = ::showStatus
        MochiApp.ping()
        showStatus()
    }

    override fun onStop() {
        MochiApp.onChanged = null
        super.onStop()
    }

    private fun showStatus() {
        val drawn = LogProvider.report?.drawn ?: 0
        status.text = when (MochiApp.status()) {
            MochiApp.Status.READY ->
                if (drawn > 0) getString(R.string.status_drawing, drawn) else getString(R.string.status_waiting)
            MochiApp.Status.NO_ANSWER -> getString(R.string.status_no_answer)
            MochiApp.Status.FAILED -> getString(R.string.status_failed)
            MochiApp.Status.NO_SCOPE -> getString(R.string.status_no_scope)
            MochiApp.Status.OFF -> getString(R.string.status_off)
        }
    }

    private fun save(next: Settings) {
        settings = next
        MochiApp.save(this, next)
    }

    private fun toneRow(parent: LinearLayout) {
        fun label() = getString(
            when (settings.tone) {
                Tone.AUTO -> R.string.tone_auto
                Tone.DARK -> R.string.tone_dark
                Tone.LIGHT -> R.string.tone_light
            },
        )
        val value = text(label(), 15f, R.color.secondary)
        val row = row(parent, getString(R.string.tone), value)
        row.setOnClickListener {
            save(settings.copy(tone = Tone.entries[(settings.tone.ordinal + 1) % Tone.entries.size]))
            value.text = label()
        }
    }

    private fun confirmRestart() {
        AlertDialog.Builder(this)
            .setTitle(R.string.restart)
            .setMessage(R.string.restart_message)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.restart) { _, _ ->
                Thread {
                    val ok = runCatching {
                        val shell = ProcessBuilder("su").redirectErrorStream(true).start()
                        shell.outputStream.bufferedWriter().use { it.write("killall com.android.systemui\nexit\n") }
                        shell.waitFor() == 0
                    }.getOrDefault(false)
                    if (!ok) runOnUiThread { toast(R.string.restart_failed) }
                }.start()
            }
            .show()
    }

    private fun exportLog() {
        val name = "mochi-glass-" + SimpleDateFormat("MMdd-HHmm", Locale.US).format(Date()) + ".txt"
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_TITLE, name)
        runCatching { @Suppress("DEPRECATION") startActivityForResult(intent, EXPORT) }.onFailure { toast(R.string.log_failed) }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        val target = data?.data ?: return
        if (requestCode != EXPORT || resultCode != RESULT_OK) return
        val saved = runCatching {
            contentResolver.openOutputStream(target, "wt")!!.use {
                val header = "Mochi Glass ${BuildConfig.VERSION_NAME}\n${Build.MODEL} · ${Build.DISPLAY} · API ${Build.VERSION.SDK_INT}\n" +
                    "status=${MochiApp.status()} ${LogProvider.report} $settings\n\n"
                it.write((header + LogProvider.read(this).ifEmpty { "(empty)\n" }).toByteArray())
            }
        }.isSuccess
        toast(if (saved) R.string.log_saved else R.string.log_failed)
    }

    // --- Views

    private fun section(page: LinearLayout, title: Int, fill: (LinearLayout) -> Unit) {
        page.addView(text(getString(title), 13f, R.color.secondary).apply { setPadding(dp(16), dp(24), 0, dp(8)) })
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply { setColor(getColor(R.color.card)); cornerRadius = dp(22).toFloat() }
            clipToOutline = true
            showDividers = LinearLayout.SHOW_DIVIDER_MIDDLE
            dividerDrawable = GradientDrawable().apply { setColor(getColor(R.color.divider)); setSize(0, 1) }
            dividerPadding = dp(16)
        }
        fill(card)
        page.addView(card, MATCH_PARENT, WRAP_CONTENT)
    }

    private fun row(parent: LinearLayout, title: String, end: View?): LinearLayout {
        val row = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(56)
            setPadding(dp(16), dp(8), dp(16), dp(8))
            val ripple = TypedValue()
            theme.resolveAttribute(android.R.attr.selectableItemBackground, ripple, true)
            setBackgroundResource(ripple.resourceId)
        }
        row.addView(text(title, 16f, R.color.label), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginEnd = dp(12) })
        end?.let { row.addView(it, WRAP_CONTENT, WRAP_CONTENT) }
        parent.addView(row, MATCH_PARENT, WRAP_CONTENT)
        return row
    }

    private fun toggle(parent: LinearLayout, title: Int, checked: Boolean, onChange: (Boolean) -> Unit) {
        val switch = Switch(this).apply {
            isChecked = checked
            contentDescription = getString(title)
            setOnCheckedChangeListener { _, on -> onChange(on) }
        }
        row(parent, getString(title), switch).setOnClickListener { switch.toggle() }
    }

    private fun action(parent: LinearLayout, title: Int, run: () -> Unit) {
        row(parent, getString(title), null).setOnClickListener { run() }
    }

    private fun slider(parent: LinearLayout, title: Int, max: Int, start: Int, label: (Int) -> String, onDone: (Int) -> Unit) {
        val value = text(label(start), 15f, R.color.secondary)
        val group = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        row(group, getString(title), value).apply { background = null; minimumHeight = dp(44) }
        group.addView(
            SeekBar(this).apply {
                this.max = max
                progress = start
                contentDescription = getString(title)
                setPadding(dp(20), dp(4), dp(20), dp(18))
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) { value.text = label(progress) }
                    override fun onStartTrackingTouch(bar: SeekBar) = Unit
                    override fun onStopTrackingTouch(bar: SeekBar) = onDone(bar.progress)
                })
            },
            MATCH_PARENT, WRAP_CONTENT,
        )
        parent.addView(group, MATCH_PARENT, WRAP_CONTENT)
    }

    private fun text(value: String, size: Float, color: Int, style: Int = Typeface.NORMAL) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(getColor(color))
        setTypeface(typeface, style)
    }

    private fun toast(message: Int) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()

    private fun dp(value: Int) = (value * resources.displayMetrics.density + 0.5f).toInt()

    private companion object {
        const val EXPORT = 1
    }
}
