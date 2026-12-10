package com.focuslock.app.ui.screens.home

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.focuslock.app.FocusLockApp
import com.focuslock.app.data.database.entities.BagEntity
import com.focuslock.app.data.database.entities.RoutineEntity
import com.focuslock.app.service.FocusLockService
import com.focuslock.app.service.RoutineScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class HomeViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as FocusLockApp
    val isSessionActive = app.preferences.isSessionActiveFlow

    val bags: StateFlow<List<BagEntity>> = app.database.bagDao().getAllBagsFlow()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _selectedMinutes = MutableStateFlow(25)
    val selectedMinutes: StateFlow<Int> = _selectedMinutes.asStateFlow()

    // Selected bag index for the Home screen bag picker
    private val _selectedBagIndex = MutableStateFlow(0)
    val selectedBagIndex: StateFlow<Int> = _selectedBagIndex.asStateFlow()

    // Live parachute count (from preferences StateFlow)
    val parachuteCount: StateFlow<Int> = app.preferences.parachutesStateFlow

    // Active one-time quick schedules only
    val activeQuickSchedules: StateFlow<List<RoutineEntity>> = app.database.routineDao()
        .getAllRoutinesFlow()
        .map { list -> list.filter { it.isEnabled && (it.id > 3L || it.activeDaysMask == 0) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun setMinutes(minutes: Int) {
        _selectedMinutes.value = minutes
    }

    fun setSelectedBagIndex(index: Int) {
        _selectedBagIndex.value = index
    }

    fun scheduleQuickLock(hour: Int, minute: Int, durationMinutes: Int, repeatDaily: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            val selectedBagId = app.preferences.getSelectedBagId()
            val routine = RoutineEntity(
                name = if (repeatDaily) "Daily Lock" else "Scheduled Lock",
                targetBagId = selectedBagId,
                startHour = hour,
                startMinute = minute,
                durationMinutes = durationMinutes,
                activeDaysMask = if (repeatDaily) 127 else 0,
                isEnabled = true
            )
            val newId = app.database.routineDao().insertRoutine(routine)
            RoutineScheduler(app).scheduleRoutine(routine.copy(id = newId))
        }
    }

    fun cancelQuickSchedule(routine: RoutineEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            RoutineScheduler(app).cancelRoutine(routine.id)
            app.database.routineDao().deleteRoutine(routine)
        }
    }

    fun startFocusSession(bag: BagEntity? = null) {
        val duration = _selectedMinutes.value
        val endTime = System.currentTimeMillis() + (duration * 60 * 1000L)
        val selectedBagId = app.preferences.getSelectedBagId()
        val targetBag = bag
            ?: bags.value.find { it.id == selectedBagId }
            ?: bags.value.firstOrNull()
            ?: BagEntity(id = selectedBagId, name = app.preferences.getActiveBagName(), isDefault = true)

        val allowed = targetBag.allowedPackages.filter { it.isNotBlank() }
        app.preferences.setActiveAllowedPackages(allowed)
        com.focuslock.app.service.FocusAccessibilityService.updateAllowedPackages(allowed.toSet())

        app.preferences.startSession(
            endTimeMillis = endTime,
            durationMinutes = duration,
            bagId = targetBag.id,
            bagName = targetBag.name,
            allowedPackages = allowed
        )

        FocusLockService.startService(app)
    }

    fun getStreak(): Int = app.preferences.getCurrentStreak()
}
