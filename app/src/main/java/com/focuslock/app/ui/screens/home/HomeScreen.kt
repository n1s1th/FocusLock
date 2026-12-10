package com.focuslock.app.ui.screens.home

import android.content.Intent
import android.provider.Settings
import java.util.Calendar
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.focuslock.app.R
import com.focuslock.app.data.database.entities.BagEntity
import com.focuslock.app.service.FocusAccessibilityService
import com.focuslock.app.ui.screens.home.components.BlockLogoView
import com.focuslock.app.ui.screens.home.components.DigitalTimerDisplay
import com.focuslock.app.ui.screens.home.components.MainModeSwitch
import com.focuslock.app.ui.screens.reels.ReelBlockDashboardScreen
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.focuslock.app.ui.screens.home.components.SlideToStart
import com.focuslock.app.ui.screens.home.components.TopHeaderBar
import com.focuslock.app.ui.screens.home.components.VerticalRulerPicker
import com.focuslock.app.ui.theme.AccentOrange
import com.focuslock.app.ui.theme.CharcoalPrimary
import com.focuslock.app.ui.theme.GoogleSans
import com.focuslock.app.ui.theme.OutlineSubtle
import com.focuslock.app.ui.theme.ScreenBackground
import com.focuslock.app.ui.theme.SecondaryGray
import com.focuslock.app.ui.theme.SecondaryMuted
import com.focuslock.app.ui.theme.SurfaceBright
import com.focuslock.app.ui.theme.SurfaceVariant

@Composable
fun HomeScreen(
    onNavigateToLock: () -> Unit,
    onNavigateToSettings: () -> Unit = {},
    onNavigateToAppConfig: (String) -> Unit = {},
    viewModel: HomeViewModel = viewModel()
) {
    val context = LocalContext.current
    val selectedMinutes by viewModel.selectedMinutes.collectAsState()
    val isSessionActive by viewModel.isSessionActive.collectAsState()
    val parachuteCount by viewModel.parachuteCount.collectAsState()

    val isAccessibilityOn = FocusAccessibilityService.isServiceRunning
    var isReelMode by remember { mutableStateOf(false) }

    // Fix 4: Use LaunchedEffect to avoid side-effects in composition body
    LaunchedEffect(isSessionActive) {
        if (isSessionActive) {
            onNavigateToLock()
        }
    }

    val hours = selectedMinutes / 60
    val minutes = selectedMinutes % 60

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ScreenBackground)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. TOP HEADER BAR
        TopHeaderBar(
            streakCount = viewModel.getStreak(),
            parachuteCount = parachuteCount,
            onProfileClick = onNavigateToSettings
        )

        MainModeSwitch(
            isReelMode = isReelMode,
            onModeChange = { isReelMode = it }
        )

        if (isReelMode) {
            ReelBlockDashboardScreen(onAppClick = onNavigateToAppConfig)
        } else {

        // Accessibility Permission Notice (compact if disabled)
        if (!isAccessibilityOn) {
            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceBright),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.WarningAmber,
                        contentDescription = "Warning",
                        tint = AccentOrange,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Permission Required",
                            fontFamily = GoogleSans,
                            fontWeight = FontWeight.Bold,
                            color = CharcoalPrimary,
                            fontSize = 12.sp
                        )
                        Text(
                            text = "Enable Accessibility for screen blocking.",
                            fontFamily = GoogleSans,
                            color = SecondaryGray,
                            fontSize = 10.sp
                        )
                    }
                    Button(
                        onClick = {
                            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = CharcoalPrimary),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text("Enable", color = SurfaceBright, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // 2. MAIN TIMER CARD (Fixed proportion, fits cleanly in viewport)
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp),
            shape = RoundedCornerShape(32.dp),
            colors = CardDefaults.cardColors(containerColor = SurfaceBright),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                DigitalTimerDisplay(
                    hours = hours,
                    minutes = minutes,
                    blockSize = 16.5.dp,
                    digitColor = CharcoalPrimary,
                    colonColor = SecondaryGray.copy(alpha = 0.7f)
                )
            }
        }

        // 3. PRESETS GRID & VERTICAL SELECTOR (Balanced 2x2 grid matching ruler)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Left Column: Swipeable 2x2 Preset Cards <-> Quick Schedule Lock
            val presetPagerState = rememberPagerState(pageCount = { 2 })
            var scheduleTimeOfDayMinutes by remember {
                val now = Calendar.getInstance()
                mutableIntStateOf(now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE))
            }
            var scheduledFeedback by remember { mutableStateOf(false) }

            LaunchedEffect(presetPagerState.currentPage) {
                if (presetPagerState.currentPage == 1) {
                    val now = Calendar.getInstance()
                    scheduleTimeOfDayMinutes = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
                    scheduledFeedback = false
                }
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HorizontalPager(
                    state = presetPagerState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    pageSpacing = 10.dp
                ) { page ->
                    if (page == 0) {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            // Row 1: "15 Minutes" & "45 Minutes"
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                PresetCard(
                                    value = "15",
                                    label = "Minutes",
                                    isSelected = selectedMinutes == 15,
                                    onClick = { viewModel.setMinutes(15) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxSize()
                                )
                                PresetCard(
                                    value = "45",
                                    label = "Minutes",
                                    isSelected = selectedMinutes == 45,
                                    onClick = { viewModel.setMinutes(45) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxSize()
                                )
                            }

                            // Row 2: "3 Hours" & "12 Hours"
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                PresetCard(
                                    value = "3",
                                    label = "Hours",
                                    isSelected = selectedMinutes == 180,
                                    onClick = { viewModel.setMinutes(180) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxSize()
                                )
                                PresetCard(
                                    value = "12",
                                    label = "Hours",
                                    isSelected = selectedMinutes == 720,
                                    onClick = { viewModel.setMinutes(720) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxSize()
                                )
                            }
                        }
                    } else {
                        QuickScheduleCard(
                            scheduleTimeOfDayMinutes = scheduleTimeOfDayMinutes,
                            selectedMinutes = selectedMinutes,
                            scheduledFeedback = scheduledFeedback,
                            onSchedule = {
                                val h = scheduleTimeOfDayMinutes / 60
                                val m = scheduleTimeOfDayMinutes % 60
                                viewModel.scheduleQuickLock(h, m, selectedMinutes, repeatDaily = false)
                                scheduledFeedback = true
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                // 2-dot page indicator
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    repeat(2) { index ->
                        val isCurrent = presetPagerState.currentPage == index
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 3.dp)
                                .size(if (isCurrent) 6.dp else 5.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isCurrent) AccentOrange
                                    else MaterialTheme.colorScheme.onBackground.copy(alpha = 0.25f)
                                )
                        )
                    }
                }
            }

            // Right Column: Vertical Time Ruler Picker (Duration on Page 0, Start Time on Page 1)
            val isSchedulePage = presetPagerState.currentPage == 1
            VerticalRulerPicker(
                selectedMinutes = if (isSchedulePage) scheduleTimeOfDayMinutes else selectedMinutes,
                onMinutesChanged = { newValue ->
                    if (isSchedulePage) {
                        scheduleTimeOfDayMinutes = newValue
                        scheduledFeedback = false
                    } else {
                        viewModel.setMinutes(newValue)
                    }
                },
                minMinutes = if (isSchedulePage) 0 else 1,
                maxMinutes = if (isSchedulePage) 1439 else 720,
                modifier = Modifier.fillMaxHeight()
            )
        }

        // 4. SLIDE TO START
        SlideToStart(
            onSlideComplete = {
                viewModel.startFocusSession()
                onNavigateToLock()
            },
            text = "SLIDE TO START"
        )
        }
    }
}

@Composable
fun PresetCard(
    value: String,
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .clip(RoundedCornerShape(28.dp))
            .clickable { onClick() },
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) CharcoalPrimary else SurfaceVariant
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = value,
                fontFamily = GoogleSans,
                fontWeight = FontWeight.Bold,
                fontSize = 28.sp,
                color = if (isSelected) SurfaceBright else CharcoalPrimary
            )
            Spacer(modifier = Modifier.height(1.dp))
            Text(
                text = label,
                fontFamily = GoogleSans,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                color = if (isSelected) SurfaceBright.copy(alpha = 0.7f) else SecondaryGray
            )
        }
    }
}

@Composable
fun QuickScheduleCard(
    selectedMinutes: Int,
    onSchedule: (hour: Int, minute: Int, repeatDaily: Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isDark = isSystemInDarkTheme()
    val cardBg = if (isDark) Color(0xFF2C2C2E) else Color(0xFFE5E5EA)
    val textPrimary = if (isDark) Color(0xFFF2F2F7) else Color(0xFF1C1C1E)
    val textMuted = if (isDark) Color(0xFF8E8E93) else Color(0xFF636366)

    var scheduleHour by remember { mutableIntStateOf(14) }
    var scheduleMinute by remember { mutableIntStateOf(0) }
    var repeatDaily by remember { mutableStateOf(false) }
    var scheduledFeedback by remember { mutableStateOf(false) }

    val amPm = if (scheduleHour < 12) "AM" else "PM"
    val displayHour = when {
        scheduleHour == 0 -> 12
        scheduleHour > 12 -> scheduleHour - 12
        else -> scheduleHour
    }
    val timeText = String.format("%02d:%02d %s", displayHour, scheduleMinute, amPm)

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .background(cardBg)
            .padding(14.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "SCHEDULE LOCK",
                color = textMuted,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp
            )

            // Tappable Time Display
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .clickable {
                        TimePickerDialog(
                            context,
                            { _, h, m ->
                                scheduleHour = h
                                scheduleMinute = m
                                scheduledFeedback = false
                            },
                            scheduleHour,
                            scheduleMinute,
                            false
                        ).show()
                    }
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(
                    text = timeText,
                    color = textPrimary,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Tap to set time · ${selectedMinutes}m",
                    color = textMuted,
                    fontSize = 11.sp
                )
            }

            // Once / Daily Toggle
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf(false to "Once", true to "Daily").forEach { (isDaily, label) ->
                    val selected = repeatDaily == isDaily
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (selected) AccentOrange else textMuted.copy(alpha = 0.15f))
                            .clickable {
                                repeatDaily = isDaily
                                scheduledFeedback = false
                            }
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = label,
                            color = if (selected) Color.White else textPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            // Schedule Lock Button
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(AccentOrange)
                    .clickable {
                        onSchedule(scheduleHour, scheduleMinute, repeatDaily)
                        scheduledFeedback = true
                    }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (scheduledFeedback) "Scheduled for $timeText" else "Schedule Lock",
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
