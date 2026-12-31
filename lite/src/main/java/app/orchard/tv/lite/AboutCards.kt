package app.orchard.tv.lite

import android.content.Context
import android.widget.LinearLayout

/** Actual four-card product information grid in the right pane, shared by layout tests. */
internal class AboutCards(context: Context) : LinearLayout(context) {
    val rows: List<List<ReadingCard>>
    private var fittedWidth = -1

    init {
        orientation = VERTICAL
        val pairs = listOf(
            R.string.halo_notice_body to R.string.bing_source_notice,
            R.string.halo_free_notice to R.string.halo_project_links_body,
        )
        rows = pairs.map { (left, right) ->
            val line = LinearLayout(context).apply { orientation = HORIZONTAL }
            addView(line, LayoutParams(-1, -2).apply { topMargin = Ui.pxi(8f) })
            listOf(left, right).mapIndexed { index, id ->
                ReadingCard(context, context.getString(id), padding = 9f).also { card ->
                    card.action = { TvSheet(context).legal(index == 1) }
                    line.addView(card, LayoutParams(0, -2, 1f).apply {
                        if (index > 0) leftMargin = Ui.pxi(10f)
                    })
                }
            }
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        if (width != fittedWidth) {
            val available = Ui.screenH - Ui.pxi(218f)
            for (half in 26 downTo 18) {
                for (line in rows) for (card in line) card.fitFont(half / 2f)
                super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
                if (measuredHeight <= available) break
            }
            fittedWidth = width
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }
}
