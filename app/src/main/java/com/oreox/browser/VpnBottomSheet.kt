package com.oreox.browser

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.util.Base64
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.materialswitch.MaterialSwitch
import kotlinx.coroutines.launch
import java.io.File

class VpnBottomSheet(
    private val onToggleVpnShield: (Boolean) -> Unit
) : BottomSheetDialogFragment() {

    private lateinit var tvStatus: TextView
    private lateinit var switchShield: MaterialSwitch
    private lateinit var loading: ProgressBar
    private lateinit var adapter: ServerAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setStyle(STYLE_NORMAL, R.style.Theme_OreoX_BottomSheet)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        return inflater.inflate(R.layout.bottom_sheet_vpn, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        tvStatus = view.findViewById(R.id.tvVpnStatus)
        switchShield = view.findViewById(R.id.switchVpnShield)
        loading = view.findViewById(R.id.vpnLoading)
        val rv = view.findViewById<RecyclerView>(R.id.rvVpnServers)
        val btnRefresh = view.findViewById<TextView>(R.id.btnRefreshServers)

        ViewCompat.setOnApplyWindowInsetsListener(view) { v, insets ->
            val nav = insets.getInsets(WindowInsetsCompat.Type.systemBars()).bottom
            v.setPadding(0, 0, 0, nav)
            insets
        }

        updateStatusUi(OreoXVpnService.isRunning)

        switchShield.setOnCheckedChangeListener { _, isChecked ->
            onToggleVpnShield(isChecked)
            updateStatusUi(isChecked)
        }

        adapter = ServerAdapter { server ->
            exportOrShareOvpn(server)
        }
        rv.layoutManager = LinearLayoutManager(requireContext())
        rv.adapter = adapter

        btnRefresh.setOnClickListener { loadServers() }
        loadServers()
    }

    override fun onStart() {
        super.onStart()
        val sheet = dialog as? BottomSheetDialog ?: return
        sheet.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        sheet.behavior.skipCollapsed = true
        sheet.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        sheet.window?.setDimAmount(0.32f)
        sheet.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            ?.setBackgroundColor(Color.TRANSPARENT)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                sheet.window?.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                sheet.window?.setBackgroundBlurRadius((30 * resources.displayMetrics.density).toInt())
            }
        }
    }

    private fun updateStatusUi(active: Boolean) {
        switchShield.isChecked = active
        tvStatus.text = if (active) {
            "Status: Connected (Unfiltered DNS 1.1.1.1)"
        } else {
            "Status: Disconnected"
        }
    }

    private fun loadServers() {
        loading.visibility = View.VISIBLE
        viewLifecycleOwner.lifecycleScope.launch {
            val result = VpnGateRepository.fetchFreeServers()
            loading.visibility = View.GONE
            result.onSuccess { servers ->
                adapter.submitList(servers)
            }.onFailure { err ->
                Toast.makeText(
                    requireContext(),
                    "Failed to load VPNGate servers: ${err.message}",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    private fun exportOrShareOvpn(server: VpnServer) {
        runCatching {
            val decoded = String(Base64.decode(server.ovpnConfigBase64, Base64.DEFAULT))
            val outFile = File(
                requireContext().getExternalFilesDir(null),
                "OreoX_${server.countryShort}_${server.ip}.ovpn"
            )
            outFile.writeText(decoded)

            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "OreoX Free VPN (${server.countryLong})")
                putExtra(Intent.EXTRA_TEXT, decoded)
            }
            startActivity(Intent.createChooser(shareIntent, "Open / Share .ovpn config"))
            Toast.makeText(
                requireContext(),
                "Saved ${outFile.name}",
                Toast.LENGTH_SHORT
            ).show()
        }.onFailure {
            Toast.makeText(requireContext(), "Invalid .ovpn config", Toast.LENGTH_SHORT).show()
        }
    }

    private class ServerAdapter(
        private val onSelect: (VpnServer) -> Unit
    ) : RecyclerView.Adapter<ServerAdapter.VH>() {

        private val items = mutableListOf<VpnServer>()

        fun submitList(newItems: List<VpnServer>) {
            items.clear()
            items.addAll(newItems)
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val v = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_vpn_server, parent, false)
            return VH(v)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val s = items[position]
            holder.tvCountry.text = "${s.countryLong} (${s.countryShort})"
            holder.tvMeta.text = "IP: ${s.ip} • Ping: ${s.pingMs}ms • ${s.speedMbps} Mbps"
            holder.btnUse.setOnClickListener { onSelect(s) }
        }

        override fun getItemCount(): Int = items.size

        class VH(view: View) : RecyclerView.ViewHolder(view) {
            val tvCountry: TextView = view.findViewById(R.id.tvServerCountry)
            val tvMeta: TextView = view.findViewById(R.id.tvServerMeta)
            val btnUse: TextView = view.findViewById(R.id.btnUseServer)
        }
    }
}
