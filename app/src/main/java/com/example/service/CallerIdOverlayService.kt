package com.example.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.OneBookApplication
import com.example.R
import com.example.callercard.CallerCardModel
import com.example.callercard.CardAction
import com.example.callercard.CardRowTone
import com.example.callercard.callerCardFromJson
import com.example.data.repository.RepoResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Shows the incoming-call card (who is calling, from CRM data) as a floating card over the ringing
 * screen when "Display over other apps" is allowed, or as a heads-up notification otherwise.
 * The content comes from [com.example.callercard.buildCallerCard]; this class only draws it.
 */
class CallerIdOverlayService : Service() {

    private var windowManager: WindowManager? = null
    private var overlayView: View? = null
    private val handler = Handler(Looper.getMainLooper())
    private val autoDismissRunnable = Runnable { stopSelf() }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val model = intent?.getStringExtra(EXTRA_CARD_JSON)?.let(::callerCardFromJson)
        if (model == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        val phone = intent.getStringExtra(EXTRA_PHONE).orEmpty()
        val docType = intent.getStringExtra(EXTRA_DOCTYPE).orEmpty()
        val docName = intent.getStringExtra(EXTRA_DOCNAME).orEmpty()

        if (Settings.canDrawOverlays(this)) {
            showOverlayCard(model, phone, docType, docName)
        } else {
            showFallbackNotification(model, docType, docName)
        }

        handler.removeCallbacks(autoDismissRunnable)
        handler.postDelayed(autoDismissRunnable, AUTO_DISMISS_MS)
        return START_NOT_STICKY
    }

    private fun openRecordIntent(docType: String, docName: String): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(OneBookApplication.EXTRA_OPEN_DOCTYPE, docType)
            putExtra(OneBookApplication.EXTRA_OPEN_DOCNAME, docName)
        }
        return PendingIntent.getActivity(
            this, (docType + docName).hashCode(), intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    private fun showOverlayCard(model: CallerCardModel, phone: String, docType: String, docName: String) {
        removeOverlay()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val dp = resources.displayMetrics.density
        fun px(v: Int) = (v * dp).toInt()

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(14), px(12), px(14), px(12))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#0F172A"))
                cornerRadius = 16 * dp
                setStroke(px(2), Color.parseColor("#14B8A6"))
            }
            elevation = 12 * dp
            contentDescription = model.spoken
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
        }

        fun label(text: String, sizeSp: Float, color: String, bold: Boolean = false, maxLines: Int = Int.MAX_VALUE) =
            TextView(this).apply {
                this.text = text
                textSize = sizeSp
                setTextColor(Color.parseColor(color))
                this.maxLines = maxLines
                ellipsize = android.text.TextUtils.TruncateAt.END
                if (bold) setTypeface(typeface, Typeface.BOLD)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val avatar = TextView(this).apply {
            text = model.initials
            textSize = 15f
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#99F6E4"))
            setTypeface(typeface, Typeface.BOLD)
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.parseColor("#134E4A")) }
            layoutParams = LinearLayout.LayoutParams(px(44), px(44)).apply { marginEnd = px(10) }
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        val titles = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            addView(label(model.title, 18f, "#F8FAFC", bold = true, maxLines = 1))
            if (model.subtitle.isNotBlank()) addView(label(model.subtitle, 13f, "#CBD5E1", maxLines = 1))
        }
        val close = ImageButton(this).apply {
            setImageResource(android.R.drawable.ic_menu_close_clear_cancel)
            setBackgroundColor(Color.TRANSPARENT)
            setColorFilter(Color.parseColor("#94A3B8"))
            contentDescription = "Dismiss caller card"
            minimumWidth = px(48); minimumHeight = px(48)
            setOnClickListener { stopSelf() }
        }
        header.addView(avatar); header.addView(titles); header.addView(close)
        card.addView(header)

        if (model.chips.isNotEmpty()) {
            val chips = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, px(8), 0, 0)
            }
            model.chips.forEach { chip ->
                chips.addView(label(chip, 12f, "#BFDBFE").apply {
                    setPadding(px(10), px(2), px(10), px(2))
                    background = GradientDrawable().apply { cornerRadius = 99f * dp; setColor(Color.parseColor("#1E3A5F")) }
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { marginEnd = px(6) }
                })
            }
            card.addView(chips)
        }

        model.rows.forEach { row ->
            val block = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, px(8), 0, 0)
            }
            if (row.label.isNotBlank()) block.addView(label(row.label, 11f, "#64748B"))
            val (size, color, bold) = when (row.tone) {
                CardRowTone.WARNING -> Triple(13f, "#FBBF24", false)
                CardRowTone.VALUE -> Triple(17f, "#F8FAFC", true)
                CardRowTone.NORMAL -> Triple(13f, "#E2E8F0", false)
            }
            block.addView(label(row.text, size, color, bold, maxLines = 3))
            card.addView(block)
        }

        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, px(12), 0, 0)
        }
        fun button(text: String, primary: Boolean, onClick: () -> Unit) = TextView(this).apply {
            this.text = text
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            minHeight = px(48)
            background = GradientDrawable().apply {
                cornerRadius = 10f * dp
                setColor(Color.parseColor(if (primary) "#0D9488" else "#1E293B"))
            }
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = px(6) }
            isClickable = true
            setOnClickListener { onClick() }
        }
        when (model.primary) {
            CardAction.OPEN_RECORD -> buttons.addView(button("Open record", true) {
                runCatching { openRecordIntent(docType, docName).send() }
                stopSelf()
            })
            CardAction.CREATE_LEAD -> {
                lateinit var create: TextView
                create = button("Create lead", true) {
                    create.text = "Creating…"
                    create.isEnabled = false
                    val app = application as OneBookApplication
                    CoroutineScope(Dispatchers.IO).launch {
                        val result = app.repository.createLeadFromNumber(phone)
                        handler.post {
                            when (result) {
                                is RepoResult.Success -> {
                                    create.text = "Open record"
                                    create.isEnabled = true
                                    create.setOnClickListener {
                                        runCatching { openRecordIntent("CRM Lead", result.data).send() }
                                        stopSelf()
                                    }
                                }
                                is RepoResult.Error -> {
                                    create.text = "Try again"
                                    create.isEnabled = true
                                }
                            }
                        }
                    }
                }
                buttons.addView(create)
            }
            null -> Unit
        }
        buttons.addView(button("Dismiss", false) { stopSelf() })
        card.addView(buttons)

        val layoutType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
        val windowFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            layoutType,
            windowFlags,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = px(48)
            horizontalMargin = 0.04f
        }

        runCatching {
            windowManager?.addView(card, params)
            overlayView = card
        }
    }

    @SuppressLint("MissingPermission")
    private fun showFallbackNotification(model: CallerCardModel, docType: String, docName: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val lines = model.rows.take(3).map { r -> if (r.label.isBlank()) r.text else "${r.label}: ${r.text}" }
        val style = NotificationCompat.InboxStyle().also { s -> lines.forEach { s.addLine(it) } }
        val builder = NotificationCompat.Builder(this, OneBookApplication.CHANNEL_POST_CALL)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Incoming: ${model.title}")
            .setContentText(listOf(model.subtitle, model.chips.joinToString(" • ")).filter { it.isNotBlank() }.joinToString(" • "))
            .setStyle(style)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
        if (model.primary == CardAction.OPEN_RECORD && docType.isNotBlank() && docName.isNotBlank()) {
            builder.addAction(0, "Open record", openRecordIntent(docType, docName))
        }
        runCatching { NotificationManagerCompat.from(this).notify(4099, builder.build()) }
    }

    private fun removeOverlay() {
        overlayView?.let { view ->
            runCatching { windowManager?.removeView(view) }
            overlayView = null
        }
    }

    override fun onDestroy() {
        handler.removeCallbacks(autoDismissRunnable)
        removeOverlay()
        runCatching { NotificationManagerCompat.from(this).cancel(4099) }
        super.onDestroy()
    }

    companion object {
        const val EXTRA_CARD_JSON = "extra_card_json"
        const val EXTRA_PHONE = "extra_phone"
        const val EXTRA_DOCTYPE = "extra_doctype"
        const val EXTRA_DOCNAME = "extra_docname"
        private const val AUTO_DISMISS_MS = 45_000L
    }
}
