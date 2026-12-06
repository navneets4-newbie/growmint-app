package com.example.ui.tools

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.FinancialCalculator
import com.example.model.*
import com.example.ui.components.ConfirmActionDialog
import com.example.ui.components.PersistentDisclaimerBanner
import com.example.ui.theme.*
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

fun goalCategoryIcon(categoryLabel: String): ImageVector {
    return when (GoalCategory.fromLabel(categoryLabel)) {
        GoalCategory.TRIP -> Icons.Default.Flight
        GoalCategory.HOUSE -> Icons.Default.Home
        GoalCategory.CAR -> Icons.Default.DirectionsCar
        GoalCategory.EMERGENCY_FUND -> Icons.Default.Shield
        GoalCategory.EDUCATION -> Icons.Default.School
        GoalCategory.CUSTOM -> Icons.Default.Star
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GoalPlannerScreen(
    profile: UserProfile,
    onAddGoal: (GoalItem) -> Unit,
    onUpdateGoalSaved: (String, Double) -> Unit = { _, _ -> },
    onEditGoal: (GoalItem) -> Unit = {},
    onAddContribution: (goalId: String, amount: Double, dateLabel: String, note: String, isWithdrawal: Boolean) -> Unit = { _, _, _, _, _ -> },
    onUndoContribution: (goalId: String, contributionId: String) -> Unit = { _, _ -> },
    onMarkCelebrationShown: (goalId: String) -> Unit = {},
    onDeleteGoal: (String) -> Unit,
    onBack: () -> Unit = {},
    showBackButton: Boolean = true,
    modifier: Modifier = Modifier
) {
    var showCreateOrEditDialog by remember { mutableStateOf(false) }
    var goalBeingEdited by remember { mutableStateOf<GoalItem?>(null) }
    var presetCategoryForNewGoal by remember { mutableStateOf(GoalCategory.TRIP.label) }
    var contributionTarget by remember { mutableStateOf<Pair<GoalItem, Boolean>?>(null) } // Pair(goal, isWithdrawal)
    var pendingDeleteGoal by remember { mutableStateOf<GoalItem?>(null) }
    var celebratingGoal by remember { mutableStateOf<GoalItem?>(null) }
    var expandedHistoryGoalIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var snackbarMessage by remember { mutableStateOf<String?>(null) }

    val analyses = remember(profile) { FinancialCalculator.analyzeAllGoals(profile) }
    val activeAnalyses = remember(analyses) { analyses.filter { !it.isCompleted } }
    val completedAnalyses = remember(analyses) { analyses.filter { it.isCompleted } }
    val goalCategories = GoalCategory.values().toList()

    // Trigger one-time celebration dialog whenever any goal reaches 100% and hasn't celebrated yet
    LaunchedEffect(profile.goals) {
        if (celebratingGoal == null) {
            val nextToCelebrate = profile.goals.firstOrNull {
                val reached = it.isCompleted || (it.targetAmount > 0.0 && it.currentAmount >= it.targetAmount)
                reached && !it.hasShownCelebration
            }
            if (nextToCelebrate != null) {
                onMarkCelebrationShown(nextToCelebrate.id)
                celebratingGoal = nextToCelebrate
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Future Goals",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                        Text(
                            text = "Track savings, milestones & monthly targets (tracking only)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    if (showBackButton) {
                        IconButton(onClick = onBack, modifier = Modifier.testTag("goal_planner_back_btn")) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            goalBeingEdited = null
                            presetCategoryForNewGoal = GoalCategory.CUSTOM.label
                            showCreateOrEditDialog = true
                        },
                        modifier = Modifier.testTag("goal_planner_add_btn")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Create Goal")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    goalBeingEdited = null
                    presetCategoryForNewGoal = GoalCategory.CUSTOM.label
                    showCreateOrEditDialog = true
                },
                containerColor = MintPrimary,
                contentColor = Color.White,
                modifier = Modifier.testTag("future_goals_fab")
            ) {
                Icon(Icons.Default.Add, contentDescription = "Add Goal")
            }
        },
        snackbarHost = {
            snackbarMessage?.let { msg ->
                Snackbar(
                    modifier = Modifier.padding(16.dp),
                    action = { TextButton(onClick = { snackbarMessage = null }) { Text("OK") } }
                ) { Text(msg) }
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item { PersistentDisclaimerBanner() }

            // Quick Add Categories Row
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Quick Create Goal",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary
                        )
                        goalCategories.chunked(3).forEach { chunk ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                chunk.forEach { cat ->
                                    OutlinedButton(
                                        onClick = {
                                            goalBeingEdited = null
                                            presetCategoryForNewGoal = cat.label
                                            showCreateOrEditDialog = true
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .defaultMinSize(minHeight = 48.dp)
                                            .testTag("quick_goal_cat_${cat.name.lowercase()}"),
                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp)
                                    ) {
                                        Icon(
                                            imageVector = goalCategoryIcon(cat.label),
                                            contentDescription = null,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(cat.label, fontSize = 11.sp, maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (analyses.isEmpty()) {
                item {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("future_goals_empty_state"),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MintPrimary.copy(alpha = 0.12f))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(CircleShape)
                                    .background(MintPrimary.copy(alpha = 0.18f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Flag,
                                    contentDescription = null,
                                    tint = MintPrimary,
                                    modifier = Modifier.size(30.dp)
                                )
                            }
                            Text(
                                text = "No Future Goals Yet",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MintPrimary
                            )
                            Text(
                                text = "Create your first goal for a trip, house, car, emergency fund, education, or anything else to track savings & celebrate milestones.",
                                style = MaterialTheme.typography.bodySmall,
                                textAlign = TextAlign.Center,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(
                                onClick = {
                                    goalBeingEdited = null
                                    presetCategoryForNewGoal = GoalCategory.TRIP.label
                                    showCreateOrEditDialog = true
                                },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("empty_state_create_goal_btn"),
                                colors = ButtonDefaults.buttonColors(containerColor = MintPrimary)
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Create First Goal", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            } else {
                // Active Goals Section
                item {
                    Text(
                        text = "Active Goals (${activeAnalyses.size})",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.testTag("active_goals_header")
                    )
                }

                if (activeAnalyses.isEmpty()) {
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                        ) {
                            Text(
                                text = "All your goals are completed! Tap + to start a new goal.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    }
                } else {
                    items(activeAnalyses, key = { it.goal.id }) { analysis ->
                        FutureGoalCard(
                            analysis = analysis,
                            currencyCode = profile.currencyCode,
                            isHistoryExpanded = expandedHistoryGoalIds.contains(analysis.goal.id),
                            onToggleHistory = {
                                val id = analysis.goal.id
                                expandedHistoryGoalIds = if (expandedHistoryGoalIds.contains(id)) {
                                    expandedHistoryGoalIds - id
                                } else {
                                    expandedHistoryGoalIds + id
                                }
                            },
                            onAddSavings = { contributionTarget = analysis.goal to false },
                            onWithdrawSavings = { contributionTarget = analysis.goal to true },
                            onEditGoal = {
                                goalBeingEdited = analysis.goal
                                showCreateOrEditDialog = true
                            },
                            onDeleteGoal = { pendingDeleteGoal = analysis.goal },
                            onUndoContribution = { contribId ->
                                onUndoContribution(analysis.goal.id, contribId)
                                snackbarMessage = "Undid entry for ${analysis.goal.name}."
                            }
                        )
                    }
                }

                // Completed Goals Section
                if (completedAnalyses.isNotEmpty()) {
                    item {
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.testTag("completed_goals_header")
                        ) {
                            Icon(Icons.Default.EmojiEvents, contentDescription = null, tint = FinanceGreen, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Completed (${completedAnalyses.size})",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = FinanceGreen
                            )
                        }
                    }

                    items(completedAnalyses, key = { "done_${it.goal.id}" }) { analysis ->
                        FutureGoalCard(
                            analysis = analysis,
                            currencyCode = profile.currencyCode,
                            isHistoryExpanded = expandedHistoryGoalIds.contains(analysis.goal.id),
                            onToggleHistory = {
                                val id = analysis.goal.id
                                expandedHistoryGoalIds = if (expandedHistoryGoalIds.contains(id)) {
                                    expandedHistoryGoalIds - id
                                } else {
                                    expandedHistoryGoalIds + id
                                }
                            },
                            onAddSavings = { contributionTarget = analysis.goal to false },
                            onWithdrawSavings = { contributionTarget = analysis.goal to true },
                            onEditGoal = {
                                goalBeingEdited = analysis.goal
                                showCreateOrEditDialog = true
                            },
                            onDeleteGoal = { pendingDeleteGoal = analysis.goal },
                            onUndoContribution = { contribId ->
                                onUndoContribution(analysis.goal.id, contribId)
                                snackbarMessage = "Undid entry for ${analysis.goal.name}."
                            }
                        )
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(80.dp)) }
        }
    }

    // Create / Edit Goal Dialog
    if (showCreateOrEditDialog) {
        val editing = goalBeingEdited
        var selectedCat by remember(editing, presetCategoryForNewGoal) {
            mutableStateOf(
                if (editing != null) GoalCategory.fromLabel(editing.category).label else presetCategoryForNewGoal
            )
        }
        var nameText by remember(editing, presetCategoryForNewGoal) {
            mutableStateOf(
                editing?.name ?: if (presetCategoryForNewGoal == GoalCategory.CUSTOM.label) "" else "$presetCategoryForNewGoal Fund"
            )
        }
        var targetText by remember(editing) {
            mutableStateOf(editing?.targetAmount?.let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() } ?: "")
        }
        var savedText by remember(editing) {
            mutableStateOf(editing?.currentAmount?.toString() ?: "0")
        }
        var deadlineText by remember(editing) {
            mutableStateOf(editing?.targetDate ?: "")
        }
        var validationError by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = { showCreateOrEditDialog = false },
            title = {
                Text(if (editing == null) "Create Future Goal" else "Edit Goal")
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Category", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    goalCategories.chunked(2).forEach { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            pair.forEach { cat ->
                                val isSel = selectedCat == cat.label
                                FilterChip(
                                    selected = isSel,
                                    onClick = {
                                        selectedCat = cat.label
                                        if (editing == null && (nameText.isBlank() || nameText.endsWith(" Fund"))) {
                                            nameText = if (cat == GoalCategory.CUSTOM) "" else "${cat.label} Fund"
                                        }
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = goalCategoryIcon(cat.label),
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    },
                                    label = { Text(cat.label, fontSize = 11.sp, maxLines = 1) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = nameText,
                        onValueChange = {
                            nameText = it
                            validationError = null
                        },
                        label = { Text("Goal Name") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("goal_dialog_name_input")
                    )

                    OutlinedTextField(
                        value = targetText,
                        onValueChange = {
                            targetText = it
                            validationError = null
                        },
                        label = { Text("Target Amount (${profile.currencyCode})") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("goal_dialog_target_input")
                    )

                    if (editing == null) {
                        OutlinedTextField(
                            value = savedText,
                            onValueChange = { savedText = it },
                            label = { Text("Starting Saved Amount (${profile.currencyCode})") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("goal_dialog_saved_input")
                        )
                    }

                    OutlinedTextField(
                        value = deadlineText,
                        onValueChange = { deadlineText = it },
                        label = { Text("Target Date (Optional, e.g. Dec 2027 or 2027-12)") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("goal_dialog_date_input")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(6 to "+6 mo", 12 to "+1 yr", 24 to "+2 yr").forEach { (mos, lbl) ->
                            SuggestionChip(
                                onClick = {
                                    val cal = Calendar.getInstance().apply { add(Calendar.MONTH, mos) }
                                    deadlineText = SimpleDateFormat("MMM yyyy", Locale.US).format(cal.time)
                                },
                                label = { Text(lbl, fontSize = 11.sp) }
                            )
                        }
                        if (deadlineText.isNotBlank()) {
                            SuggestionChip(
                                onClick = { deadlineText = "" },
                                label = { Text("Clear", fontSize = 11.sp) }
                            )
                        }
                    }

                    validationError?.let { err ->
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                            color = FinanceRed,
                            modifier = Modifier.testTag("goal_dialog_error")
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val parsedTarget = targetText.trim().toDoubleOrNull()
                        val err = FinancialCalculator.validateGoalInput(nameText, parsedTarget)
                        if (err != null) {
                            validationError = err
                        } else if (editing == null) {
                            val initialSaved = (savedText.trim().toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)
                            val newGoal = GoalItem(
                                name = nameText.trim(),
                                targetAmount = parsedTarget!!,
                                currentAmount = initialSaved,
                                targetDate = deadlineText.trim(),
                                category = selectedCat
                            )
                            onAddGoal(newGoal)
                            showCreateOrEditDialog = false
                            snackbarMessage = "Created goal: ${newGoal.name}"
                        } else {
                            onEditGoal(
                                editing.copy(
                                    name = nameText.trim(),
                                    targetAmount = parsedTarget!!,
                                    targetDate = deadlineText.trim(),
                                    category = selectedCat
                                )
                            )
                            showCreateOrEditDialog = false
                            goalBeingEdited = null
                            snackbarMessage = "Updated goal: ${nameText.trim()}"
                        }
                    },
                    modifier = Modifier.testTag("goal_dialog_save_btn"),
                    colors = ButtonDefaults.buttonColors(containerColor = MintPrimary)
                ) {
                    Text(if (editing == null) "Create Goal" else "Save Changes")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showCreateOrEditDialog = false
                    goalBeingEdited = null
                }) { Text("Cancel") }
            }
        )
    }

    // Add Savings / Withdraw Savings Dialog
    contributionTarget?.let { (goal, isWithdrawal) ->
        var amountText by remember(goal, isWithdrawal) { mutableStateOf("") }
        var dateText by remember(goal, isWithdrawal) {
            mutableStateOf(SimpleDateFormat("MMM dd, yyyy", Locale.US).format(Date()))
        }
        var noteText by remember(goal, isWithdrawal) { mutableStateOf("") }
        var contribError by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = { contributionTarget = null },
            title = {
                Text(if (isWithdrawal) "Withdraw from ${goal.name}" else "Add Savings to ${goal.name}")
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Currently saved: ${CurrenciesAndCountries.format(goal.currentAmount, profile.currencyCode)} of ${CurrenciesAndCountries.format(goal.targetAmount, profile.currencyCode)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Tracking only — does not change your linked bank balance.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MintPrimary
                    )
                    OutlinedTextField(
                        value = amountText,
                        onValueChange = {
                            amountText = it
                            contribError = null
                        },
                        label = { Text("Amount (${profile.currencyCode})") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("contrib_amount_input")
                    )
                    OutlinedTextField(
                        value = dateText,
                        onValueChange = { dateText = it },
                        label = { Text("Date") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("contrib_date_input")
                    )
                    OutlinedTextField(
                        value = noteText,
                        onValueChange = { noteText = it },
                        label = { Text("Note (Optional)") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("contrib_note_input")
                    )
                    contribError?.let { err ->
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            color = FinanceRed
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val amt = amountText.trim().toDoubleOrNull()
                        if (amt == null || amt <= 0.0) {
                            contribError = "Please enter an amount greater than 0."
                        } else if (isWithdrawal && amt > goal.currentAmount) {
                            contribError = "Cannot withdraw more than currently saved (${CurrenciesAndCountries.format(goal.currentAmount, profile.currencyCode)})."
                        } else {
                            onAddContribution(
                                goal.id,
                                amt,
                                dateText.trim(),
                                noteText.trim(),
                                isWithdrawal
                            )
                            contributionTarget = null
                            snackbarMessage = if (isWithdrawal) {
                                "Withdrew ${CurrenciesAndCountries.format(amt, profile.currencyCode)} from ${goal.name}."
                            } else {
                                "Added ${CurrenciesAndCountries.format(amt, profile.currencyCode)} to ${goal.name}."
                            }
                        }
                    },
                    modifier = Modifier.testTag("contrib_confirm_btn"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isWithdrawal) FinanceRed else MintPrimary
                    )
                ) {
                    Text(if (isWithdrawal) "Withdraw" else "Save Contribution")
                }
            },
            dismissButton = {
                TextButton(onClick = { contributionTarget = null }) { Text("Cancel") }
            }
        )
    }

    // Delete Goal Confirmation Dialog
    pendingDeleteGoal?.let { g ->
        ConfirmActionDialog(
            title = "Delete Goal '${g.name}'?",
            summaryLines = listOf("Removes this goal and its contribution history from Future Goals."),
            confirmLabel = "Delete",
            isDestructive = true,
            onConfirm = {
                onDeleteGoal(g.id)
                snackbarMessage = "Deleted ${g.name}."
                pendingDeleteGoal = null
            },
            onDismiss = { pendingDeleteGoal = null }
        )
    }

    // One-Time Goal Reached Celebration + Confetti Animation
    celebratingGoal?.let { reachedGoal ->
        GoalCelebrationDialog(
            goal = reachedGoal,
            currencyCode = profile.currencyCode,
            onDismiss = { celebratingGoal = null }
        )
    }
}

@Composable
private fun FutureGoalCard(
    analysis: GoalPlanAnalysis,
    currencyCode: String,
    isHistoryExpanded: Boolean,
    onToggleHistory: () -> Unit,
    onAddSavings: () -> Unit,
    onWithdrawSavings: () -> Unit,
    onEditGoal: () -> Unit,
    onDeleteGoal: () -> Unit,
    onUndoContribution: (String) -> Unit
) {
    val g = analysis.goal
    val badgeColor = when {
        analysis.isCompleted -> FinanceGreen
        analysis.isOnTrack -> FinanceGreen
        analysis.statusLabel == "Tight pace" -> MintAccentGold
        !analysis.hasTargetDate -> MintPrimary
        else -> FinanceRed
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("goal_plan_card_${g.id}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (analysis.isCompleted) {
                FinanceGreen.copy(alpha = 0.11f)
            } else {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
            }
        )
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // Header: Icon + Category + Name + Status
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background((if (analysis.isCompleted) FinanceGreen else MintPrimary).copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = goalCategoryIcon(g.category),
                            contentDescription = g.category,
                            tint = if (analysis.isCompleted) FinanceGreen else MintPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = g.name,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                        Text(
                            text = g.category,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Surface(color = badgeColor.copy(alpha = 0.18f), shape = RoundedCornerShape(8.dp)) {
                    Text(
                        text = if (analysis.isCompleted) "Completed" else analysis.statusLabel,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = badgeColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            // Saved / Target / Percentage / Remaining
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Saved: ${CurrenciesAndCountries.format(g.currentAmount, currencyCode)}",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                        color = MintPrimary
                    )
                    Text(
                        text = "Target: ${CurrenciesAndCountries.format(g.targetAmount, currencyCode)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "${analysis.percentageComplete}%",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                        color = badgeColor,
                        modifier = Modifier.testTag("goal_pct_${g.id}")
                    )
                    Text(
                        text = "Remaining: ${CurrenciesAndCountries.format(analysis.remainingAmount, currencyCode)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            LinearProgressIndicator(
                progress = { analysis.progressFraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(RoundedCornerShape(5.dp)),
                color = badgeColor,
                trackColor = MaterialTheme.colorScheme.surface
            )

            // Milestone Feedback (25%, 50%, 75%)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf(25, 50, 75).forEach { milestone ->
                    val reached = analysis.percentageComplete >= milestone
                    Surface(
                        color = if (reached) FinanceGreen.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (reached) {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = "$milestone% reached",
                                    tint = FinanceGreen,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                            }
                            Text(
                                text = "$milestone%",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = if (reached) FinanceGreen else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            val milestoneFeedbackText = when {
                analysis.isCompleted -> "100% milestone reached! Goal completed."
                analysis.highestMilestonePercent == 75 -> "75% milestone reached! Almost at the finish line."
                analysis.highestMilestonePercent == 50 -> "50% milestone reached! You're halfway there."
                analysis.highestMilestonePercent == 25 -> "25% milestone reached! Strong start."
                else -> "Next milestone: 25% (${CurrenciesAndCountries.format(g.targetAmount * 0.25, currencyCode)})"
            }
            Text(
                text = milestoneFeedbackText,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = if (analysis.highestMilestonePercent > 0 || analysis.isCompleted) FinanceGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("goal_milestone_msg_${g.id}")
            )

            // Monthly Saving Needed (only when target date exists)
            if (analysis.hasTargetDate && !analysis.isCompleted) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "Monthly saving needed (${analysis.monthsRemaining} mos left)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "${CurrenciesAndCountries.format(analysis.monthlyAmountNeeded, currencyCode)} / mo",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold),
                                color = MintPrimary,
                                modifier = Modifier.testTag("goal_monthly_needed_${g.id}")
                            )
                        }
                        Text(
                            text = "Target: ${g.targetDate}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else if (!analysis.hasTargetDate && !analysis.isCompleted) {
                Text(
                    text = "No target date set — save at your own pace",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Primary Actions: Add savings + Withdraw + Edit + Delete
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onAddSavings,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("goal_add_savings_btn_${g.id}"),
                    colors = ButtonDefaults.buttonColors(containerColor = MintPrimary),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Default.AddCircleOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Add savings", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }

                if (g.currentAmount > 0.0) {
                    OutlinedButton(
                        onClick = onWithdrawSavings,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("goal_withdraw_btn_${g.id}"),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text("Withdraw", fontSize = 12.sp)
                    }
                }

                IconButton(
                    onClick = onEditGoal,
                    modifier = Modifier.testTag("goal_edit_btn_${g.id}")
                ) {
                    Icon(Icons.Default.Edit, contentDescription = "Edit ${g.name}", tint = MintPrimary)
                }

                IconButton(
                    onClick = onDeleteGoal,
                    modifier = Modifier.testTag("goal_delete_btn_${g.id}")
                ) {
                    Icon(Icons.Default.DeleteOutline, contentDescription = "Delete ${g.name}", tint = FinanceRed)
                }
            }

            // Contributions History & Per-Entry Undo
            if (g.contributions.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 40.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onToggleHistory)
                        .padding(vertical = 4.dp)
                        .testTag("goal_history_toggle_${g.id}"),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Contribution history (${g.contributions.size})",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MintPrimary
                    )
                    Icon(
                        imageVector = if (isHistoryExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = "Toggle history",
                        tint = MintPrimary
                    )
                }

                AnimatedVisibility(visible = isHistoryExpanded) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        g.contributions.forEach { entry ->
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        val prefix = if (entry.isWithdrawal) "-" else "+"
                                        Text(
                                            text = "$prefix${CurrenciesAndCountries.format(entry.amount, currencyCode)}",
                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                            color = if (entry.isWithdrawal) FinanceRed else FinanceGreen
                                        )
                                        val meta = listOfNotNull(
                                            entry.dateLabel.ifBlank { null },
                                            entry.note.ifBlank { null }
                                        ).joinToString(" • ")
                                        if (meta.isNotBlank()) {
                                            Text(
                                                text = meta,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    TextButton(
                                        onClick = { onUndoContribution(entry.id) },
                                        modifier = Modifier.testTag("undo_contrib_${entry.id}")
                                    ) {
                                        Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = null, modifier = Modifier.size(15.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Undo", fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class ConfettiParticle(
    val startXFraction: Float,
    val startYFraction: Float,
    val vx: Float,
    val vy: Float,
    val sizeDp: Float,
    val rotationSpeed: Float,
    val color: Color
)

@Composable
private fun GoalCelebrationDialog(
    goal: GoalItem,
    currencyCode: String,
    onDismiss: () -> Unit
) {
    val confettiColors = remember {
        listOf(
            Color(0xFF00875A),
            Color(0xFF48D8A0),
            Color(0xFFF59E0B),
            Color(0xFF3B82F6),
            Color(0xFFEC4899),
            Color(0xFF10B981)
        )
    }
    val particles = remember(goal.id) {
        val rng = Random(goal.id.hashCode())
        List(52) { idx ->
            val angle = rng.nextFloat() * 3.14159f * 2f
            val speed = 0.25f + rng.nextFloat() * 0.55f
            ConfettiParticle(
                startXFraction = rng.nextFloat(),
                startYFraction = -0.05f - rng.nextFloat() * 0.35f,
                vx = cos(angle) * speed * 0.25f,
                vy = 0.45f + sin(angle) * 0.1f + rng.nextFloat() * 0.5f,
                sizeDp = 7f + rng.nextFloat() * 7f,
                rotationSpeed = (rng.nextFloat() - 0.5f) * 360f,
                color = confettiColors[idx % confettiColors.size]
            )
        }
    }

    var elapsedSec by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(goal.id) {
        val start = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                elapsedSec = ((now - start) / 1_000_000_000f)
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.55f)),
            contentAlignment = Alignment.Center
        ) {
            // Confetti Canvas Overlay
            Canvas(modifier = Modifier.fillMaxSize()) {
                val loopTime = elapsedSec % 3.2f
                particles.forEach { p ->
                    val px = ((p.startXFraction + p.vx * loopTime) % 1.0f + 1.0f) % 1.0f * size.width
                    val py = (p.startYFraction + p.vy * loopTime) * size.height
                    if (py in -30f..(size.height + 30f)) {
                        val sizePx = p.sizeDp.dp.toPx()
                        rotate(degrees = p.rotationSpeed * loopTime, pivot = Offset(px, py)) {
                            drawRect(
                                color = p.color,
                                topLeft = Offset(px - sizePx / 2f, py - sizePx / 2f),
                                size = Size(sizePx, sizePx * 0.6f)
                            )
                        }
                    }
                }
            }

            Card(
                modifier = Modifier
                    .padding(24.dp)
                    .widthIn(max = 420.dp)
                    .fillMaxWidth()
                    .testTag("goal_celebration_dialog"),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(68.dp)
                            .clip(CircleShape)
                            .background(FinanceGreen.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = goalCategoryIcon(goal.category),
                            contentDescription = goal.category,
                            tint = FinanceGreen,
                            modifier = Modifier.size(36.dp)
                        )
                    }

                    Text(
                        text = "Goal reached! 🎉 You can now proceed with your plan.",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                        color = FinanceGreen,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("goal_celebration_message")
                    )

                    Text(
                        text = "${goal.name} (${goal.category})",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        textAlign = TextAlign.Center
                    )

                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Saved: ${CurrenciesAndCountries.format(goal.currentAmount, currencyCode)}",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                color = MintPrimary
                            )
                            Text(
                                text = "Target: ${CurrenciesAndCountries.format(goal.targetAmount, currencyCode)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Button(
                        onClick = onDismiss,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("goal_celebration_ok_btn"),
                        colors = ButtonDefaults.buttonColors(containerColor = FinanceGreen)
                    ) {
                        Text("Awesome!", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
