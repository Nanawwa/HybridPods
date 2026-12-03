package com.nanawwa.hybridpods.pods

import com.nanawwa.hybridpods.device.BatteryForm
import com.nanawwa.hybridpods.utils.miuiStrongToast.data.BatteryParams
import com.nanawwa.hybridpods.utils.miuiStrongToast.data.PodParams

/** Representative battery snapshots that respect each model's declared physical layout. */
internal object SimulatedBatteryFixtures {
    fun forForm(form: BatteryForm): BatteryParams = when (form) {
        BatteryForm.SINGLE_DEVICE -> BatteryParams(
            left = PodParams(battery = 88, isCharging = false, isConnected = true),
        )
        BatteryForm.TWS_TWO_WAY -> BatteryParams(
            left = PodParams(battery = 88, isCharging = false, isConnected = true),
            right = PodParams(battery = 76, isCharging = false, isConnected = true),
        )
        BatteryForm.TWS_THREE_WAY -> BatteryParams(
            left = PodParams(battery = 88, isCharging = false, isConnected = true),
            right = PodParams(battery = 76, isCharging = false, isConnected = true),
            case = PodParams(battery = 91, isCharging = true, isConnected = true),
        )
        BatteryForm.NONE -> BatteryParams()
    }
}
