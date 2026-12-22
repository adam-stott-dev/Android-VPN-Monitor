package io.github.adamstottdev.vpnmonitor.settings

import android.content.Context
import android.content.res.TypedArray
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.StateListDrawable
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.widget.GridLayout
import android.widget.SeekBar
import androidx.appcompat.app.AlertDialog
import androidx.preference.Preference
import androidx.preference.PreferenceViewHolder
import io.github.adamstottdev.vpnmonitor.R
import kotlin.math.roundToInt

/**
 * Picks a colour: ready-made ones, or any colour with three sliders. Everything works
 * with a remote's arrow keys as well as touch.
 */
class ColorPreference(context: Context, attrs: AttributeSet?) : Preference(context, attrs) {
    private var color = Color.WHITE

    init {
        widgetLayoutResource = R.layout.preference_color
    }

    override fun onGetDefaultValue(a: TypedArray, index: Int): Any = a.getColor(index, Color.WHITE)

    override fun onSetInitialValue(defaultValue: Any?) {
        color = getPersistedInt(defaultValue as? Int ?: color)
        summary = hex(color)
    }

    override fun onBindViewHolder(holder: PreferenceViewHolder) {
        super.onBindViewHolder(holder)
        holder.findViewById(R.id.swatch)?.background = circle(color)
    }

    override fun onClick() {
        preferenceManager.showDialog(this)
    }

    private fun save(new: Int) {
        if (!callChangeListener(new)) return
        color = new
        persistInt(new)
        summary = hex(new)
        notifyChanged()
    }

    fun showDialog(context: Context) {
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_color, null)
        val sample = view.findViewById<View>(R.id.sample)
        val hue = view.findViewById<SeekBar>(R.id.hue)
        val strength = view.findViewById<SeekBar>(R.id.strength)
        val brightness = view.findViewById<SeekBar>(R.id.brightness)
        var chosen = color

        fun showSliders(c: Int) {
            val hsv = FloatArray(3).also { Color.colorToHSV(c, it) }
            hue.progress = hsv[0].roundToInt()
            strength.progress = (hsv[1] * 100).roundToInt()
            brightness.progress = (hsv[2] * 100).roundToInt()
        }

        val onSlide = object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, value: Int, fromUser: Boolean) {
                if (!fromUser) return
                chosen = Color.HSVToColor(
                    floatArrayOf(hue.progress.toFloat(), strength.progress / 100f, brightness.progress / 100f),
                )
                sample.background = circle(chosen)
            }

            override fun onStartTrackingTouch(bar: SeekBar) = Unit
            override fun onStopTrackingTouch(bar: SeekBar) = Unit
        }
        sample.background = circle(chosen)
        showSliders(chosen)
        // Whole rainbow in about 36 presses of the remote; the others in 20.
        hue.keyProgressIncrement = 10
        strength.keyProgressIncrement = 5
        brightness.keyProgressIncrement = 5
        for (bar in listOf(hue, strength, brightness)) bar.setOnSeekBarChangeListener(onSlide)

        val dialog = AlertDialog.Builder(context)
            .setTitle(title)
            .setView(view)
            .setPositiveButton(R.string.color_use) { _, _ -> save(chosen) }
            .setNegativeButton(android.R.string.cancel, null)
            .create()

        val grid = view.findViewById<GridLayout>(R.id.swatches)
        val names = context.resources.getStringArray(R.array.color_names)
        val values = context.resources.getIntArray(R.array.color_values)
        val density = context.resources.displayMetrics.density
        values.forEachIndexed { i, value ->
            grid.addView(
                View(context).apply {
                    background = selectable(value, density)
                    contentDescription = names[i]
                    isFocusable = true
                    isClickable = true
                    setOnClickListener {
                        save(value)
                        dialog.dismiss()
                    }
                    if (value == color) post { requestFocus() }
                },
                GridLayout.LayoutParams().apply {
                    width = (48 * density).toInt()
                    height = (48 * density).toInt()
                },
            )
        }
        dialog.show()
    }

    private fun hex(c: Int) = String.format("#%06X", c and 0xFFFFFF)

    private fun circle(c: Int) = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(c)
        setStroke(2, 0x66FFFFFF)
    }

    /** A circle with a clear white ring around it while the remote is on it. */
    private fun selectable(c: Int, density: Float): StateListDrawable {
        fun inset(d: GradientDrawable, dp: Int) = LayerDrawable(arrayOf(d)).apply {
            setLayerInset(0, (dp * density).toInt(), (dp * density).toInt(), (dp * density).toInt(), (dp * density).toInt())
        }
        val focused = LayerDrawable(
            arrayOf(
                inset(GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setStroke((3 * density).toInt(), Color.WHITE)
                }, 1),
                inset(circle(c), 7),
            ),
        )
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), focused)
            addState(intArrayOf(android.R.attr.state_pressed), focused)
            addState(intArrayOf(), inset(circle(c), 6))
        }
    }
}
