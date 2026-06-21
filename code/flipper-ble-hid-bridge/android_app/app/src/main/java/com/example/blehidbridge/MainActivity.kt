package com.example.blehidbridge

import android.Manifest
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.blehidbridge.databinding.ActivityMainBinding

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private val adapter = DeviceAdapter(::onDeviceTapped)

    // ── Permission request ────────────────────────────────────────────────────

    private val requestPermissions =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
            if (grants.values.all { it }) loadPairedDevices()
            else Toast.makeText(this, "Bluetooth permission required", Toast.LENGTH_LONG).show()
        }

    // ── Lifecycle ─────────────────────────────────────────────────────────────

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.recyclerView.layoutManager = LinearLayoutManager(this)
        binding.recyclerView.adapter = adapter

        binding.btnRefresh.setOnClickListener { checkPermissionsAndLoad() }
    }

    override fun onResume() {
        super.onResume()
        checkPermissionsAndLoad()
    }

    // ── Bluetooth permissions ─────────────────────────────────────────────────

    private fun checkPermissionsAndLoad() {
        val needed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            arrayOf(Manifest.permission.BLUETOOTH, Manifest.permission.ACCESS_FINE_LOCATION)
        }

        val missing = needed.filter {
            checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED
        }

        if (missing.isEmpty()) loadPairedDevices()
        else requestPermissions.launch(missing.toTypedArray())
    }

    // ── Device list ───────────────────────────────────────────────────────────

    private fun loadPairedDevices() {
        val btManager = getSystemService(BluetoothManager::class.java)
        val btAdapter = btManager?.adapter

        if (btAdapter == null || !btAdapter.isEnabled) {
            binding.tvEmpty.text = "Bluetooth is off"
            binding.tvEmpty.visibility = View.VISIBLE
            adapter.submitList(emptyList())
            return
        }

        val allBonded = btAdapter.bondedDevices.sortedBy { it.name }
        val flipperDevices = allBonded
            .filter { it.name?.contains("Flipper", ignoreCase = true) == true }

        // Show only Flipper devices if found; otherwise show everything so user can pick
        val devices = if (flipperDevices.isNotEmpty()) flipperDevices else allBonded

        adapter.submitList(devices)
        binding.tvEmpty.visibility = if (devices.isEmpty()) View.VISIBLE else View.GONE
        binding.tvEmpty.text = if (devices.isEmpty())
            "No paired Bluetooth devices found.\nPair your Flipper in system Bluetooth settings."
        else if (flipperDevices.isEmpty())
            "No 'Flipper' device found — showing all bonded devices."
        else ""
    }

    private fun onDeviceTapped(device: BluetoothDevice) {
        val intent = Intent(this, KeyboardActivity::class.java).apply {
            putExtra(KeyboardActivity.EXTRA_DEVICE_ADDRESS, device.address)
            putExtra(KeyboardActivity.EXTRA_DEVICE_NAME, device.name ?: device.address)
        }
        startActivity(intent)
    }
}

// ── RecyclerView adapter ──────────────────────────────────────────────────────

private class DeviceAdapter(
    private val onClick: (BluetoothDevice) -> Unit
) : RecyclerView.Adapter<DeviceAdapter.VH>() {

    private var items: List<BluetoothDevice> = emptyList()

    fun submitList(list: List<BluetoothDevice>) {
        items = list
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_device, parent, false)
        return VH(view)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val device = items[position]
        holder.name.text = device.name ?: "Unknown"
        holder.address.text = device.address
        holder.itemView.setOnClickListener { onClick(device) }
    }

    override fun getItemCount() = items.size

    class VH(view: View) : RecyclerView.ViewHolder(view) {
        val name: TextView = view.findViewById(R.id.tvName)
        val address: TextView = view.findViewById(R.id.tvAddress)
    }
}
