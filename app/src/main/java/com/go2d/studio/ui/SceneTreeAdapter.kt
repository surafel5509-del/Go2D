package com.go2d.studio.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.go2d.engine.scene.Node

/**
 * Flattened, indent-aware adapter for the scene hierarchy panel. Rebuilt when
 * the tree changes; each row knows its node id and depth for indentation.
 */
class SceneTreeAdapter(
    private val onNodeClick: (Long) -> Unit,
    private val onNodeLongClick: (Long, View) -> Unit
) : RecyclerView.Adapter<SceneTreeAdapter.Holder>() {

    class Row(val node: Node, val depth: Int)

    class Holder(view: View) : RecyclerView.ViewHolder(view) {
        val indent: View = view.findViewById(android.R.id.text1)
        val label: TextView = view.findViewById(android.R.id.text2)
    }

    private var rows: List<Row> = emptyList()
    private var selectedId: Long = -1L

    fun submit(root: Node, selected: Long) {
        val out = ArrayList<Row>()
        flatten(root, 0, out)
        rows = out
        selectedId = selected
        notifyDataSetChanged()
    }

    private fun flatten(node: Node, depth: Int, out: MutableList<Row>) {
        for (child in node.children) {
            out.add(Row(child, depth))
            flatten(child, depth + 1, out)
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val view = LayoutInflater.from(parent.context)
            .inflate(android.R.layout.simple_list_item_2, parent, false)
        return Holder(view)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val row = rows[position]
        val prefix = "  ".repeat(row.depth)
        val icon = when {
            row.node.hasComponent(com.go2d.engine.scene.SpriteComponent.TYPE) -> "[spr]"
            row.node.hasComponent(com.go2d.engine.scene.PhysicsBodyComponent.TYPE) -> "[phy]"
            row.node.hasComponent(com.go2d.engine.scene.LightComponent.TYPE) -> "[lit]"
            else -> "[   ]"
        }
        (holder.indent as TextView).text = "$prefix$icon ${row.node.name}"
        holder.label.text = "id ${row.node.id} · ${row.node.componentCount} components"
        holder.itemView.isSelected = row.node.id == selectedId
        holder.itemView.setOnClickListener { onNodeClick(row.node.id) }
        holder.itemView.setOnLongClickListener {
            onNodeLongClick(row.node.id, holder.itemView)
            true
        }
    }

    override fun getItemCount(): Int = rows.size
}
