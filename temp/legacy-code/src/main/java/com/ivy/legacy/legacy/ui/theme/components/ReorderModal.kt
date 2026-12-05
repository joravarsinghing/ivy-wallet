package com.ivy.wallet.ui.theme.components

import android.annotation.SuppressLint
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.ItemTouchHelper.*
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.ivy.design.l0_system.UI
import com.ivy.legacy.utils.numberBetween
import com.ivy.legacy.utils.swap
import com.ivy.design.system.JvyReorderFrame
import com.ivy.design.system.JvyReorderRow
import com.ivy.design.system.JvySpacing
import com.ivy.design.system.JvyTypography
import androidx.compose.material3.MaterialTheme
import com.ivy.ui.R
import com.ivy.wallet.domain.data.Reorderable

@Deprecated("Old design system. Use `:ivy-design` and Material3")
@Suppress("UNCHECKED_CAST", "ParameterNaming")
@Composable
fun <T : Reorderable> BoxScope.ReorderModalSingleType(
    visible: Boolean,
    initialItems: List<T>,
    dismiss: () -> Unit,
    onUpdateItemOrderNum: (item: T, newOrderNum: Double) -> Unit = { _, _ -> },
    onReordered: ((List<T>) -> Unit)? = null,
    itemLabel: (T) -> String
) {
    ReorderModal<T>(
        visible = visible,
        initialItems = initialItems,
        dismiss = dismiss,
        onUpdateItemOrderNum = { _, item, newOrderNum ->
            onUpdateItemOrderNum(item, newOrderNum)
        },
        onReordered = { listAny ->
            onReordered?.invoke(
                listAny as? List<T> ?: error("List<T> cast exception.")
            )
        },
        itemLabel = { itemLabel(it as T) }
    )
}

@Deprecated("Old design system. Use `:ivy-design` and Material3")
@Suppress("ParameterNaming")
@Composable
fun <T : Reorderable> BoxScope.ReorderModal(
    visible: Boolean,
    initialItems: List<Any>,
    dismiss: () -> Unit,
    onUpdateItemOrderNum: (
        itemsInNewOrder: List<Any>,
        item: T,
        newOrderNum: Double
    ) -> Unit = { _, _, _ -> },
    onReordered: ((List<Any>) -> Unit)? = null,
    itemLabel: (Any) -> String
) {
    if (!visible) return

    var items by remember { mutableStateOf(initialItems) }
    val orderNumUpdates = remember { mutableMapOf<T, Double>() }

    Dialog(onDismissRequest = dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        JvyReorderFrame(
            title = stringResource(R.string.reorder),
            onClose = dismiss,
            scrollBody = false,
            onSave = {
                orderNumUpdates.forEach { (item, newOrderNum) ->
                    onUpdateItemOrderNum(items, item, newOrderNum)
                }
                onReordered?.invoke(items)
                dismiss()
            },
        ) {
            Text(stringResource(R.string.jvy_reorder_instructions),
                Modifier.padding(horizontal = JvySpacing.PageGutter), style = JvyTypography.Supporting,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            val colorMedium = UI.colors.medium
            AndroidView(
                modifier = Modifier.fillMaxWidth(),
                factory = { context ->
                    RecyclerView(context).apply {
                        val itemTouchHelper = itemTouchHelper<T>(colorMedium = colorMedium)
                        adapter = Adapter<T>(
                            itemTouchHelper = itemTouchHelper,
                            itemLabel = itemLabel,
                            addItemOrderNumUpdate = { item, newOrderNum ->
                                orderNumUpdates[item] = newOrderNum
                            },
                            onReorderInternalList = { reorderedItems -> items = reorderedItems },
                        )
                        layoutManager = LinearLayoutManager(context)
                        itemTouchHelper.attachToRecyclerView(this)
                        adapter<T>().display(items)
                    }
                },
            )
        }
    }
}

@Deprecated("Old design system. Use `:ivy-design` and Material3")
@Suppress("UNCHECKED_CAST")
private class Adapter<T : Reorderable>(
    private val itemTouchHelper: ItemTouchHelper,
    private val itemLabel: (Any) -> String,
    private val addItemOrderNumUpdate: (item: T, orderNum: Double) -> Unit,
    private val onReorderInternalList: (List<Any>) -> Unit
) : RecyclerView.Adapter<Adapter<T>.ItemViewHolder>() {
    val data = mutableListOf<Any>()

    @SuppressLint("NotifyDataSetChanged")
    fun display(items: List<Any>) {
        data.clear()
        data.addAll(items)
        notifyDataSetChanged()
    }

    fun moveItem(from: Int, to: Int) {
        data.add(to, data.removeAt(from))
        notifyItemMoved(from, to)
    }

    fun onItemMoved(item: T, to: Int) {
        val newOrderNum = calculateOrderNum<T>(
            itemsInNewOrder = data,
            to = to
        )

        data[to] = item.withNewOrderNum(newOrderNum) as? T
            ?: error("Incorrect Reorderable implementation for $item")
        addItemOrderNumUpdate(item, newOrderNum)
    }

    fun onReorderInternalList() {
        onReorderInternalList(data.toList())
    }

    /** Same accounting-order update as dragging, without a precision gesture. */
    @SuppressLint("NotifyDataSetChanged")
    private fun moveBy(from: Int, delta: Int) {
        val to = from + delta
        if (from !in data.indices || to !in data.indices) return
        val item = data[from] as? T ?: return
        if (data[to] !is Reorderable) return
        data.swap(from, to)
        onItemMoved(item, to)
        onReorderInternalList()
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ItemViewHolder {
        return ItemViewHolder(ComposeView(parent.context))
    }

    override fun onBindViewHolder(holder: ItemViewHolder, position: Int) {
        holder.display(
            item = data[position],
            itemLabel = itemLabel,
            position = position
        )
    }

    override fun getItemCount() = data.size

    inner class ItemViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        fun display(item: Any, itemLabel: (Any) -> String, position: Int) {
            (itemView as ComposeView).setContent {
                val label = itemLabel(item)
                JvyReorderRow(
                    label = label,
                    canMoveUp = item is Reorderable && data.getOrNull(position - 1) is Reorderable,
                    canMoveDown = item is Reorderable && data.getOrNull(position + 1) is Reorderable,
                    onMove = { delta -> moveBy(bindingAdapterPosition, delta) },
                    leading = if (item is Reorderable) {
                        {
                            IvyIcon(
                                modifier = Modifier.size(JvySpacing.TouchTarget)
                                    .pointerInput(Unit) {
                                        detectTapGestures(onPress = { itemTouchHelper.startDrag(this@ItemViewHolder) })
                                    }
                                    .testTag("reorder_drag_handle")
                                    .padding(10.dp),
                                contentDescription = stringResource(R.string.jvy_drag_reorder_item, label),
                                icon = R.drawable.ic_drag_handle,
                                tint = UI.colors.gray,
                            )
                        }
                    } else null,
                ) {
                    Text(label, Modifier.padding(vertical = JvySpacing.Related), style = MaterialTheme.typography.titleSmall,
                        color = UI.colors.pureInverse)
                }
            }
        }
    }
}

@Suppress("UNCHECKED_CAST")
private fun <T : Reorderable> itemTouchHelper(
    colorMedium: Color,
): ItemTouchHelper {
    // 1. Note that I am specifying all 4 directions.
    //    Specifying START and END also allows
    //    more organic dragging than just specifying UP and DOWN.
    val simpleItemTouchCallback = object : ItemTouchHelper.SimpleCallback(UP or DOWN, 0) {
        var movedItem: T? = null
        var finalTo: Int? = null

        override fun onMove(
            recyclerView: RecyclerView,
            viewHolder: RecyclerView.ViewHolder,
            target: RecyclerView.ViewHolder
        ): Boolean {
            val adapter = recyclerView.adapter<T>()

            val from = viewHolder.adapterPosition
            val to = target.adapterPosition

            val targetItem = adapter.data.getOrNull(from) as? T ?: return false
            if (adapter.data.getOrNull(to) !is Reorderable) return false

            if (movedItem == null) {
                movedItem = targetItem
            }
            finalTo = to

            adapter.moveItem(from, to)

            return true
        }

        override fun onSwiped(
            viewHolder: RecyclerView.ViewHolder,
            direction: Int
        ) {
            // 4. Code block for horizontal swipe.
            //    ItemTouchHelper handles horizontal swipe as well, but
            //    it is not relevant with reordering. Ignoring here.
        }

        // 1. This callback is called when a ViewHolder is selected.
        //    We highlight the ViewHolder here.
        override fun onSelectedChanged(
            viewHolder: RecyclerView.ViewHolder?,
            actionState: Int
        ) {
            super.onSelectedChanged(viewHolder, actionState)

            if (actionState == ACTION_STATE_DRAG) {
                viewHolder?.itemView?.setBackgroundColor(colorMedium.toArgb())
            }
        }

        override fun clearView(
            recyclerView: RecyclerView,
            viewHolder: RecyclerView.ViewHolder
        ) {
            super.clearView(recyclerView, viewHolder)
            viewHolder.itemView.background = null
            val adapter = recyclerView.adapter<T>()
            if (movedItem != null && finalTo != null) {
                adapter.onItemMoved(movedItem!!, finalTo!!)
                recyclerView.post { adapter.notifyItemRangeChanged(0, adapter.itemCount) }
            }
            adapter.onReorderInternalList()

            movedItem = null
            finalTo = null
        }
    }
    return ItemTouchHelper(simpleItemTouchCallback)
}

@Suppress("UNCHECKED_CAST")
private fun <T : Reorderable> RecyclerView.adapter() = adapter as? Adapter<T>
    ?: error("Adapter not set or wrong adapter set to recyclerview.")

@Suppress("UNCHECKED_CAST")
private fun <T : Reorderable> calculateOrderNum(
    itemsInNewOrder: List<*>,
    to: Int
): Double {
    val itemBefore = itemsInNewOrder.getOrNull(to - 1) as? T
    val itemAfter = itemsInNewOrder.getOrNull(to + 1) as? T

    return when {
        itemBefore != null && itemAfter != null -> {
            numberBetween(
                itemBefore.getItemOrderNum(),
                itemAfter.getItemOrderNum()
            )
        }

        itemBefore != null && itemAfter == null -> {
            // It's last in it's priority
            itemBefore.getItemOrderNum() + 1
        }

        itemBefore == null && itemAfter != null -> {
            // It's first in it's priority
            itemAfter.getItemOrderNum() - 1
        }

        else -> 0.0
    }
}
