package com.nayanbc.blocker

import android.app.Activity
import android.content.Intent
import android.net.VpnService
import android.os.Bundle
import android.widget.*
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.ViewGroup
import android.text.InputType

class MainActivity : Activity() {
    private lateinit var listBox: LinearLayout
    private lateinit var status: TextView
    private val prefs by lazy { getSharedPreferences("nayan_bc", MODE_PRIVATE) }
    private val domains: MutableSet<String>
        get() = prefs.getStringSet("domains", emptySet())!!.toMutableSet()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
        refreshList()
        status.text = if (BlockVpnService.running) "Protection is ON" else "Protection is OFF"
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun label(text: String, size: Float, color: Int, bold: Boolean = false): TextView =
        TextView(this).apply {
            this.text = text
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(null, Typeface.BOLD)
        }

    private fun buildUi() {
        val bg = Color.rgb(11, 11, 16)
        val panel = Color.rgb(24, 24, 32)
        val white = Color.rgb(245, 245, 250)
        val muted = Color.rgb(155, 155, 170)
        val purple = Color.rgb(139, 92, 246)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(30), dp(22), dp(18))
            setBackgroundColor(bg)
        }
        val brand = label("Nayan BC", 27f, white, true)
        root.addView(brand)
        root.addView(label("Block websites across your phone", 13f, muted).apply {
            setPadding(0, dp(4), 0, dp(20))
        })

        val statusCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            setBackgroundColor(panel)
        }
        status = label("Protection is OFF", 15f, white, true)
        statusCard.addView(status)
        statusCard.addView(label("Local VPN · Domain filtering", 12f, muted).apply {
            setPadding(0, dp(5), 0, 0)
        })
        root.addView(statusCard, LinearLayout.LayoutParams(-1, -2))

        val start = Button(this).apply {
            text = "Start protection"
            setTextColor(Color.WHITE)
            setBackgroundTintList(android.content.res.ColorStateList.valueOf(purple))
            setOnClickListener { startProtection() }
        }
        root.addView(start, LinearLayout.LayoutParams(-1, dp(50)).apply { topMargin = dp(14) })

        val addRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(24), 0, dp(10))
        }
        addRow.addView(label("Blocked domains", 18f, white, true), LinearLayout.LayoutParams(0, -2, 1f))
        val add = Button(this).apply {
            text = "+ Add"
            setTextColor(Color.WHITE)
            setBackgroundTintList(android.content.res.ColorStateList.valueOf(purple))
            setOnClickListener { showAddDialog() }
        }
        addRow.addView(add)
        root.addView(addRow)

        listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply { addView(listBox) }
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(label("Example: youtube.com blocks its subdomains too.", 11f, muted).apply {
            setPadding(0, dp(12), 0, 0)
        })
        setContentView(root)
    }

    private fun normalizeDomain(raw: String): String? {
        var value = raw.trim().lowercase()
        value = value.removePrefix("https://").removePrefix("http://")
        value = value.substringBefore('/').substringBefore('?').substringBefore('#').trimEnd('.')
        if (value.startsWith("*.")) value = value.removePrefix("*.")
        if (value.isBlank() || value.length > 253 || value.contains(':') || value.contains(' ')) return null
        val labels = value.split('.')
        if (labels.size < 2 || labels.any { it.isBlank() || it.length > 63 ||
                !it.matches(Regex("[a-z0-9](?:[a-z0-9-]*[a-z0-9])?")) }) return null
        return value
    }

    private fun showAddDialog() {
        val input = EditText(this).apply {
            hint = "example.com"
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        val wrap = LinearLayout(this).apply {
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(input, LinearLayout.LayoutParams(-1, -2))
        }
        android.app.AlertDialog.Builder(this)
            .setTitle("Add domain")
            .setView(wrap)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Add") { _, _ ->
                val domain = normalizeDomain(input.text.toString())
                if (domain == null) {
                    Toast.makeText(this, "Enter a valid domain, e.g. youtube.com", Toast.LENGTH_LONG).show()
                } else {
                    val updated = domains
                    updated.add(domain)
                    prefs.edit().putStringSet("domains", updated).apply()
                    refreshList()
                }
            }.show()
    }

    private fun refreshList() {
        if (!::listBox.isInitialized) return
        listBox.removeAllViews()
        val items = domains.sorted()
        if (items.isEmpty()) {
            listBox.addView(label("No domains added yet.", 13f, Color.LTGRAY).apply {
                setPadding(dp(4), dp(18), 0, dp(18))
            })
        }
        items.forEach { domain ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14), dp(5), dp(6), dp(5))
                setBackgroundColor(Color.rgb(24, 24, 32))
            }
            row.addView(label(domain, 14f, Color.WHITE), LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                gravity = Gravity.CENTER_VERTICAL
            })
            val remove = Button(this).apply {
                text = "Remove"
                textSize = 11f
                setTextColor(Color.rgb(248, 113, 113))
                setOnClickListener {
                    val updated = domains
                    updated.remove(domain)
                    prefs.edit().putStringSet("domains", updated).apply()
                    refreshList()
                }
            }
            row.addView(remove)
            listBox.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        }
    }

    private fun startProtection() {
        val intent = VpnService.prepare(this)
        if (intent != null) startActivityForResult(intent, 100)
        else onActivityResult(100, RESULT_OK, null)
    }

    @Deprecated("Deprecated in Android API but retained for broad compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 100 && resultCode == RESULT_OK) {
            val service = Intent(this, BlockVpnService::class.java).setAction(BlockVpnService.ACTION_START)
            startForegroundService(service)
            status.text = "Protection is ON"
        }
    }
}
