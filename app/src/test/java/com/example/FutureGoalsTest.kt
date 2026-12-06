package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.FinancialCalculator
import com.example.data.GrowMintRepository
import com.example.model.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FutureGoalsTest {

    private lateinit var context: Context
    private lateinit var repository: GrowMintRepository

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        repository = GrowMintRepository(context)
        repository.deleteAllUserData()
    }

    @Test
    fun validateGoalInput_rejectsBlankNameAndZeroOrNegativeTargets() {
        assertNotNull(FinancialCalculator.validateGoalInput("", 500.0))
        assertNotNull(FinancialCalculator.validateGoalInput("   ", 500.0))
        assertNotNull(FinancialCalculator.validateGoalInput("Trip", 0.0))
        assertNotNull(FinancialCalculator.validateGoalInput("Trip", -250.0))
        assertNotNull(FinancialCalculator.validateGoalInput("Trip", Double.NaN))
        assertNull(FinancialCalculator.validateGoalInput("Japan Trip", 2500.0))
    }

    @Test
    fun analyzeGoal_withAndWithoutTargetDate_calculatesMonthlyNeedAndMilestones() {
        val cal = Calendar.getInstance().apply { add(Calendar.MONTH, 6) }
        val sixMonthsOut = SimpleDateFormat("yyyy-MM", Locale.US).format(cal.time)

        val noDateGoal = GoalItem(
            id = "g_nodate",
            name = "Emergency Reserve",
            targetAmount = 1000.0,
            currentAmount = 520.0,
            targetDate = "",
            category = GoalCategory.EMERGENCY_FUND.label
        )
        val noDateAnalysis = FinancialCalculator.analyzeGoal(noDateGoal, monthlySurplus = 400.0, activeGoalsCount = 1)
        assertFalse(noDateAnalysis.hasTargetDate)
        assertEquals(0, noDateAnalysis.monthsRemaining)
        assertEquals(0.0, noDateAnalysis.monthlyAmountNeeded, 0.01)
        assertEquals(52, noDateAnalysis.percentageComplete)
        assertEquals(480.0, noDateAnalysis.remainingAmount, 0.01)
        assertEquals(listOf(25, 50), noDateAnalysis.reachedMilestones)
        assertEquals(50, noDateAnalysis.highestMilestonePercent)
        assertFalse(noDateAnalysis.isCompleted)

        val datedGoal = GoalItem(
            id = "g_dated",
            name = "Europe Trip",
            targetAmount = 1200.0,
            currentAmount = 900.0,
            targetDate = sixMonthsOut,
            category = GoalCategory.TRIP.label
        )
        val datedAnalysis = FinancialCalculator.analyzeGoal(datedGoal, monthlySurplus = 500.0, activeGoalsCount = 1)
        assertTrue(datedAnalysis.hasTargetDate)
        assertEquals(6, datedAnalysis.monthsRemaining)
        assertEquals(300.0, datedAnalysis.remainingAmount, 0.01)
        assertEquals(50.0, datedAnalysis.monthlyAmountNeeded, 0.01)
        assertEquals(75, datedAnalysis.percentageComplete)
        assertEquals(listOf(25, 50, 75), datedAnalysis.reachedMilestones)
        assertEquals(75, datedAnalysis.highestMilestonePercent)
    }

    @Test
    fun addWithdrawUndoAndOverTarget_areTrackingOnly_andClampPercentageAt100() {
        val initialProfile = UserProfile(
            currencyCode = "INR",
            monthlyIncome = 50000.0,
            currentBalance = 12345.0,
            isOnboarded = true
        )
        repository.updateProfile(initialProfile)

        val goal = GoalItem(
            id = "g_car",
            name = "New Car",
            targetAmount = 1000.0,
            currentAmount = 0.0,
            targetDate = "",
            category = GoalCategory.CAR.label
        )
        repository.addGoalItem(goal)

        // Contribution 1: +300
        assertTrue(repository.addGoalContribution("g_car", 300.0, "2026-03-01", "Bonus"))
        // Contribution 2: +900 (exceeds 1000 target)
        assertTrue(repository.addGoalContribution("g_car", 900.0, "2026-03-10", "Extra"))

        var updatedGoal = repository.userProfile.value.goals.first { it.id == "g_car" }
        assertEquals(1200.0, updatedGoal.currentAmount, 0.01)
        assertTrue(updatedGoal.isCompleted)

        val overTargetAnalysis = FinancialCalculator.analyzeGoal(updatedGoal, monthlySurplus = 1000.0, activeGoalsCount = 1)
        assertEquals(100, overTargetAnalysis.percentageComplete)
        assertEquals(0.0, overTargetAnalysis.remainingAmount, 0.01)
        assertTrue(overTargetAnalysis.isCompleted)

        // Tracking-only invariant: user's main virtual balance must remain completely unchanged
        assertEquals(12345.0, repository.userProfile.value.currentBalance, 0.01)

        // Withdraw 400 -> drops to 800, no longer completed
        assertTrue(repository.addGoalContribution("g_car", 400.0, "2026-03-12", "Unexpected repair", isWithdrawal = true))
        updatedGoal = repository.userProfile.value.goals.first { it.id == "g_car" }
        assertEquals(800.0, updatedGoal.currentAmount, 0.01)
        assertFalse(updatedGoal.isCompleted)

        // Undo the withdrawal -> restores to 1200 and completed again
        val withdrawalId = updatedGoal.contributions.first { it.isWithdrawal }.id
        assertTrue(repository.undoGoalContribution("g_car", withdrawalId))
        updatedGoal = repository.userProfile.value.goals.first { it.id == "g_car" }
        assertEquals(1200.0, updatedGoal.currentAmount, 0.01)
        assertTrue(updatedGoal.isCompleted)
        assertEquals(12345.0, repository.userProfile.value.currentBalance, 0.01)
    }

    @Test
    fun celebrationFlag_persistsAcrossRepositoryReloads_andTriggersStrictlyOnce() {
        val goal = GoalItem(
            id = "g_house",
            name = "House Down Payment",
            targetAmount = 500.0,
            currentAmount = 400.0,
            category = GoalCategory.HOUSE.label
        )
        repository.addGoalItem(goal)
        assertFalse(repository.userProfile.value.goals.first().hasShownCelebration)

        repository.addGoalContribution("g_house", 150.0, "2026-03-15", "Final boost")
        val reachedGoal = repository.userProfile.value.goals.first { it.id == "g_house" }
        assertTrue(reachedGoal.isCompleted)
        assertFalse(reachedGoal.hasShownCelebration)

        repository.markGoalCelebrationShown("g_house")
        assertTrue(repository.userProfile.value.goals.first { it.id == "g_house" }.hasShownCelebration)

        // Reload repository from SharedPreferences to verify persistence
        val reloaded = GrowMintRepository(context)
        val persistedGoal = reloaded.userProfile.value.goals.first { it.id == "g_house" }
        assertTrue(persistedGoal.isCompleted)
        assertTrue(persistedGoal.hasShownCelebration)
        assertEquals(1, persistedGoal.contributions.size)
    }

    @Test
    fun editAndDeleteGoal_updatesFieldsAndCleansUpSplitAllocations() {
        val goal = GoalItem(
            id = "g_edu",
            name = "Degree Course",
            targetAmount = 2000.0,
            currentAmount = 500.0,
            targetDate = "2027-06",
            category = GoalCategory.EDUCATION.label
        )
        repository.addGoalItem(goal)
        repository.updateGoalSplitAllocations(listOf(GoalSplitAllocation("g_edu", 50)))
        assertEquals(1, repository.userProfile.value.goalSplitAllocations.size)

        repository.editGoalItem(
            goal.copy(
                name = "Master's Degree",
                targetAmount = 3000.0,
                targetDate = "",
                category = GoalCategory.CUSTOM.label
            )
        )
        val edited = repository.userProfile.value.goals.first { it.id == "g_edu" }
        assertEquals("Master's Degree", edited.name)
        assertEquals(3000.0, edited.targetAmount, 0.01)
        assertEquals("", edited.targetDate)
        assertEquals(500.0, edited.currentAmount, 0.01) // preserves saved progress

        repository.deleteGoalItem("g_edu")
        assertTrue(repository.userProfile.value.goals.isEmpty())
        assertTrue(repository.userProfile.value.goalSplitAllocations.isEmpty())
    }

    @Test
    fun autoIncomeSplit_optionallyCreditsAssignedGoalsAndUndoRevertsBoth() {
        // Set up user with buffer already met so rules stay exact (50 Needs / 20 Savings / 20 Wants / 10 Invest)
        val profile = UserProfile(
            monthlyIncome = 1000.0,
            expenses = listOf(ExpenseItem(category = "Rent", amount = 500.0)),
            emergencyBufferMonthsTarget = 1.0,
            isOnboarded = true,
            splitRules = listOf(
                SplitEnvelopeRule(EnvelopeType.NEEDS, 50),
                SplitEnvelopeRule(EnvelopeType.SAVINGS, 20),
                SplitEnvelopeRule(EnvelopeType.FUN, 20),
                SplitEnvelopeRule(EnvelopeType.INVESTMENTS, 10)
            )
        )
        repository.updateProfile(profile)
        // Seed emergency fund >= 500 so investing isn't locked and Savings stays 20%
        repository.executeIncomeSplit(3000.0, "Seed")
        // Manually check Savings rule behavior first with NO goals assigned
        val noGoalTrip = GoalItem(id = "g_trip", name = "Trip", targetAmount = 1000.0, category = GoalCategory.TRIP.label)
        val noGoalHouse = GoalItem(id = "g_house", name = "House", targetAmount = 2000.0, category = GoalCategory.HOUSE.label)
        repository.addGoalItem(noGoalTrip)
        repository.addGoalItem(noGoalHouse)

        // Split 1000 with NO goal assignment -> goals remain at 0
        repository.executeIncomeSplit(1000.0, "Paycheck 1")
        assertEquals(0.0, repository.userProfile.value.goals.first { it.id == "g_trip" }.currentAmount, 0.01)
        assertEquals(0.0, repository.userProfile.value.goals.first { it.id == "g_house" }.currentAmount, 0.01)

        // Now assign 60% of Savings (20% of 1000 = 200 -> 120) to Trip, 40% (80) to House
        repository.updateGoalSplitAllocations(
            listOf(
                GoalSplitAllocation("g_trip", 60),
                GoalSplitAllocation("g_house", 40)
            )
        )
        val savingsBefore = repository.envelopes.value.first { it.type == EnvelopeType.SAVINGS }.balance
        repository.executeIncomeSplit(1000.0, "Paycheck 2")

        val savingsAfter = repository.envelopes.value.first { it.type == EnvelopeType.SAVINGS }.balance
        assertEquals(200.0, savingsAfter - savingsBefore, 0.01) // envelope split unchanged!

        val tripAfter = repository.userProfile.value.goals.first { it.id == "g_trip" }
        val houseAfter = repository.userProfile.value.goals.first { it.id == "g_house" }
        assertEquals(120.0, tripAfter.currentAmount, 0.01)
        assertEquals(80.0, houseAfter.currentAmount, 0.01)

        // Undo last transfer -> reverts BOTH envelope balance and goal tracking contributions
        assertTrue(repository.undoLastTransfer())
        val savingsReverted = repository.envelopes.value.first { it.type == EnvelopeType.SAVINGS }.balance
        assertEquals(savingsBefore, savingsReverted, 0.01)
        assertEquals(0.0, repository.userProfile.value.goals.first { it.id == "g_trip" }.currentAmount, 0.01)
        assertEquals(0.0, repository.userProfile.value.goals.first { it.id == "g_house" }.currentAmount, 0.01)
    }
}
