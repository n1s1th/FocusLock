package com.focuslock.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.focuslock.app.FocusLockApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class RoutineAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context?, intent: Intent?) {
        if (context == null || intent == null) return
        val app = FocusLockApp.instance

        val routineId = intent.getLongExtra("routine_id", -1L)
        val routineName = intent.getStringExtra("routine_name") ?: "Scheduled Routine"
        val bagId = intent.getLongExtra("bag_id", 1L)
        val durationMinutes = intent.getIntExtra("duration_minutes", 30)

        Log.d("RoutineReceiver", "Automated routine triggered: $routineName ($durationMinutes mins)")

        val pendingResult = goAsync()
        app.applicationScope.launch(Dispatchers.IO) {
            try {
                // If session is already active, ignore or extend
                if (!app.preferences.isSessionActive()) {
                    val endTime = System.currentTimeMillis() + (durationMinutes * 60 * 1000L)

                    val bag = app.database.bagDao().getBagById(bagId)
                    val bagName = bag?.name ?: "Scheduled Bag"
                    val allowed = bag?.allowedPackages?.filter { it.isNotBlank() } ?: emptyList()
                    app.preferences.setActiveAllowedPackages(allowed)
                    com.focuslock.app.service.FocusAccessibilityService.updateAllowedPackages(allowed.toSet())

                    app.preferences.startSession(endTime, durationMinutes, bagId, bagName, allowed)
                    FocusLockService.startService(context)
                }

                // Reschedule repeating routines; disable one-time routines after firing
                val routine = app.database.routineDao().getRoutineById(routineId)
                if (routine != null && routine.isEnabled) {
                    if (routine.activeDaysMask == 0) {
                        app.database.routineDao().toggleRoutine(routine.id, false)
                    } else {
                        RoutineScheduler(context).scheduleRoutine(routine)
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
