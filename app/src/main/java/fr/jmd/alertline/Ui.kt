package fr.jmd.alertline

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/** Petits outils pour une interface simple : gros boutons colorés, cartes arrondies. */
object Ui {
    val GREEN = Color.rgb(27, 158, 90)
    val BLUE = Color.rgb(30, 90, 200)
    val ORANGE = Color.rgb(230, 126, 0)
    val RED = Color.rgb(198, 40, 40)
    val GRAY = Color.rgb(96, 125, 139)
    val LIGHT = Color.rgb(221, 228, 236)
    val BG = Color.rgb(238, 243, 249)
    val TEXT = Color.rgb(30, 40, 50)

    fun dp(ctx: Context, v: Int): Int = (v * ctx.resources.displayMetrics.density).toInt()

    fun rounded(ctx: Context, color: Int, radiusDp: Float = 14f): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = radiusDp * ctx.resources.displayMetrics.density
        }

    fun button(ctx: Context, text: String, color: Int, sp: Float = 18f, onClick: () -> Unit): Button =
        Button(ctx).apply {
            this.text = text
            textSize = sp
            setAllCaps(false)
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
            background = RippleDrawable(
                ColorStateList.valueOf(Color.argb(90, 255, 255, 255)),
                rounded(ctx, color), null
            )
            minimumHeight = dp(ctx, 56)
            minHeight = dp(ctx, 56)
            stateListAnimator = null
            setOnClickListener { onClick() }
        }

    fun label(ctx: Context, text: String, sp: Float = 16f, color: Int = TEXT, bold: Boolean = false): TextView =
        TextView(ctx).apply {
            this.text = text
            textSize = sp
            setTextColor(color)
            if (bold) setTypeface(null, Typeface.BOLD)
            setPadding(0, dp(ctx, 3), 0, dp(ctx, 3))
        }

    /** Pastille de statut (texte blanc sur fond coloré). */
    fun chip(ctx: Context, text: String, color: Int): TextView =
        TextView(ctx).apply {
            this.text = text
            textSize = 14f
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
            background = rounded(ctx, color, 20f)
            setPadding(dp(ctx, 12), dp(ctx, 5), dp(ctx, 12), dp(ctx, 5))
        }

    fun card(ctx: Context): LinearLayout =
        LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            val p = dp(ctx, 16)
            setPadding(p, p, p, p)
            background = rounded(ctx, Color.WHITE, 18f)
            elevation = dp(ctx, 3).toFloat()
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, dp(ctx, 8), 0, dp(ctx, 8)) }
        }
}
