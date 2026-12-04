package com.example.legisly.adapters

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.example.legisly.databinding.ItemBillBinding
import com.example.legisly.models.Bill

class BillAdapter(
    private var bills: List<Bill> = emptyList(),
    private val onBillClick: (Bill) -> Unit
) : RecyclerView.Adapter<BillAdapter.BillViewHolder>() {

    class BillViewHolder(
        val binding: ItemBillBinding
    ) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int
    ): BillViewHolder {

        val binding = ItemBillBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )

        return BillViewHolder(binding)
    }

    override fun onBindViewHolder(
        holder: BillViewHolder,
        position: Int
    ) {
        val bill = bills[position]

        holder.binding.apply {
            billNumber.text = bill.number
            billTitle.text = bill.title

            // Some bills have no status that fits the
            // standard codes. Hide the chip instead of
            // showing "Unknown".
            if (bill.status.isBlank()) {
                billStatus.visibility = View.GONE
            } else {
                billStatus.visibility = View.VISIBLE

                billStatus.text = bill.status

                val statusColor = when (bill.status.lowercase()) {
                    "passed" -> Color.rgb(220, 252, 231)
                    "failed", "vetoed" -> Color.rgb(254, 226, 226)
                    "introduced" -> Color.rgb(219, 234, 254)
                    "engrossed", "enrolled" -> Color.rgb(254, 243, 199)
                    else -> Color.rgb(229, 231, 235)
                }

                val textColor = when (bill.status.lowercase()) {
                    "passed" -> Color.rgb(22, 101, 52)
                    "failed", "vetoed" -> Color.rgb(153, 27, 27)
                    "introduced" -> Color.rgb(30, 64, 175)
                    "engrossed", "enrolled" -> Color.rgb(146, 64, 14)
                    else -> Color.rgb(75, 85, 99)
                }

                billStatus.setTextColor(textColor)

                val badgeBackground = GradientDrawable().apply {
                    setColor(statusColor)
                    cornerRadius = 20f
                }

                billStatus.background = badgeBackground
            }

            billLastAction.text =
                if (bill.lastAction.isBlank()) {
                    "Latest action: Not available"
                } else {
                    "Latest action: ${bill.lastAction}"
                }

            billActionDate.text =
                if (bill.lastActionDate.isBlank()) {
                    "Date unavailable"
                } else {
                    "Date: ${bill.lastActionDate}"
                }

            root.setOnClickListener {
                onBillClick(bill)
            }
        }
    }

    override fun getItemCount(): Int = bills.size

    fun updateBills(newBills: List<Bill>) {
        bills = newBills
        notifyDataSetChanged()
    }
}