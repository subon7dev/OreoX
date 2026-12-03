package com.oreox.browser

import android.content.Intent
import android.os.Bundle
import android.util.Base64
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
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
        val btnRefresh = view.findViewById<Button>(R.id.btnRefreshServers)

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
            val btnUse: Button = view.findViewById(R.id.btnUseServer)
        }
    }
}
