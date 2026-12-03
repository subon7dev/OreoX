package com.oreox.browser

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.materialswitch.MaterialSwitch

class PrivacySettingsBottomSheet(
    private val onSettingsChanged: () -> Unit
) : BottomSheetDialogFragment() {

    private lateinit var tvSummary: TextView
    private lateinit var tvBreakdown: TextView

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        return inflater.inflate(R.layout.bottom_sheet_privacy, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val switchAd = view.findViewById<MaterialSwitch>(R.id.switchAdBlocker)
        val switchPopup = view.findViewById<MaterialSwitch>(R.id.switchPopupBlocker)
        val switchCosmetic = view.findViewById<MaterialSwitch>(R.id.switchCosmeticFilter)
        val btnReset = view.findViewById<Button>(R.id.btnResetStats)
        tvSummary = view.findViewById(R.id.tvStatsSummary)
        tvBreakdown = view.findViewById(R.id.tvStatsBreakdown)

        switchAd.isChecked = BlockingPreferences.adBlockerEnabled
        switchPopup.isChecked = BlockingPreferences.popupBlockerEnabled
        switchCosmetic.isChecked = BlockingPreferences.cosmeticFilteringEnabled

        switchAd.setOnCheckedChangeListener { _, isChecked ->
            BlockingPreferences.setAdBlocker(isChecked)
            onSettingsChanged()
        }
        switchPopup.setOnCheckedChangeListener { _, isChecked ->
            BlockingPreferences.setPopupBlocker(isChecked)
            onSettingsChanged()
        }
        switchCosmetic.setOnCheckedChangeListener { _, isChecked ->
            BlockingPreferences.setCosmeticFiltering(isChecked)
            onSettingsChanged()
        }

        btnReset.setOnClickListener {
            BlockingPreferences.resetStats()
            refreshStats()
            onSettingsChanged()
            Toast.makeText(requireContext(), "Blocking statistics reset", Toast.LENGTH_SHORT).show()
        }

        refreshStats()
    }

    private fun refreshStats() {
        val sessionTotal = BlockingPreferences.getSessionBlockedAll()
        val lifetimeTotal = BlockingPreferences.getTotalBlockedAll()
        tvSummary.text = "Session: $sessionTotal  •  Total: $lifetimeTotal"
        tvBreakdown.text =
            "Ads: ${BlockingPreferences.totalAds.get()}  •  " +
            "Trackers: ${BlockingPreferences.totalTrackers.get()}  •  " +
            "Popups: ${BlockingPreferences.totalPopups.get()}"
    }
}
