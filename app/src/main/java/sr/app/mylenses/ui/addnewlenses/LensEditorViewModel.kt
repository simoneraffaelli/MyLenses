package sr.app.mylenses.ui.addnewlenses

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.joda.time.DateTime
import org.joda.time.LocalDate
import sr.app.mylenses.ui.attemptWrite
import sr.app.mylenses.utils.data.enums.Duration
import sr.app.mylenses.utils.data.enums.Type
import sr.app.mylenses.utils.data.model.Lens
import sr.app.mylenses.utils.data.model.LensPair
import sr.app.mylenses.utils.data.repository.LensStore
import sr.app.mylenses.utils.log.LogEvent
import sr.app.mylenses.utils.log.e

internal data class LensDraft(val duration: Duration, val start: DateTime, val originalDay: LocalDate?) {
    fun needsCorrection(today: LocalDate): Boolean {
        val day = start.toLocalDate()
        return day > today && day != originalDay
    }
}

internal data class LensEditorUiState(
    val left: LensDraft? = null,
    val right: LensDraft? = null,
    val saving: Boolean = false,
    val saved: Boolean = false,
    val failed: Boolean = false,
    val confirmingRemoval: Boolean = false,
    val stale: Boolean = false
) {
    val ready get() = left != null && right != null
    val busy get() = saving || saved || stale
}

internal class LensEditorViewModel(
    private val lenses: LensStore,
    private val handle: SavedStateHandle,
    private val now: () -> DateTime = { DateTime.now() }
) : ViewModel() {
    private val pairId = handle.get<Long>("pairId") ?: 0L
    val editing get() = pairId != 0L
    private val state = MutableStateFlow(LensEditorUiState())
    val uiState = state.asStateFlow()

    init {
        load()
    }

    private fun load() {
        state.value = LensEditorUiState()
        viewModelScope.launch {
            try {
                if (pairId == 0L) {
                    val latestId = lenses.latestPairId()
                    val original = handle.get<Long>("latestPairId")
                    if (original != null && original != latestId) {
                        state.value = LensEditorUiState(stale = true)
                        return@launch
                    }
                    handle["latestPairId"] = latestId
                    val (left, right) = lenses.lastDurations()
                    val today = now()
                    state.value = LensEditorUiState(
                        draft(Type.Left, left, today), draft(Type.Right, right, today)
                    )
                } else {
                    val pair = lenses.getActiveLensPair()
                    state.value = if (pair == null || pair.id != pairId) {
                        LensEditorUiState(stale = true)
                    } else {
                        LensEditorUiState(
                            draft(Type.Left, pair.leftLens.duration, pair.leftLens.initDate),
                            draft(Type.Right, pair.rightLens.duration, pair.rightLens.initDate)
                        )
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                e(LogEvent.LENSES_READ, failure)
                state.update { it.copy(failed = true) }
            }
        }
    }

    private fun draft(eye: Type, duration: Duration, start: DateTime): LensDraft {
        val selected = handle.get<Int>("$eye.duration")?.let { Duration.fromInt(it) } ?: duration
        val day = handle.get<String>("$eye.day")?.let { LocalDate.parse(it) } ?: start.toLocalDate()
        // A stored opening day can be ahead of the local clock after travelling.
        val original = start.toLocalDate().takeIf { pairId != 0L }
        return LensDraft(
            selected.takeUnless { it == Duration.undefined } ?: Duration.weekly,
            if (day == original) start else start.withDate(minOf(day, now().toLocalDate())),
            original
        ).also { remember(eye, it) }
    }

    private fun remember(eye: Type, draft: LensDraft) {
        handle["$eye.duration"] = draft.duration.days
        handle["$eye.day"] = draft.start.toLocalDate().toString()
    }

    fun selectDuration(eye: Type, duration: Duration) {
        if (duration != Duration.undefined) change(eye) { it.copy(duration = duration) }
    }

    fun selectDay(eye: Type, day: LocalDate) {
        if (day <= now().toLocalDate()) change(eye) { it.copy(start = it.start.withDate(day)) }
    }

    private fun change(eye: Type, transform: (LensDraft) -> LensDraft) {
        val current = state.value
        if (current.busy || current.confirmingRemoval) return
        val original = if (eye == Type.Left) current.left else current.right
        val updated = transform(original ?: return)
        if (updated == original) return
        remember(eye, updated)
        state.value = if (eye == Type.Left) current.copy(left = updated, failed = false)
        else current.copy(right = updated, failed = false)
    }

    fun save() {
        val current = state.value
        if (current.busy || current.confirmingRemoval) return
        if (!current.ready && current.failed) return load()
        val left = current.left ?: return
        val right = current.right ?: return
        val today = now().toLocalDate()
        if (left.needsCorrection(today) || right.needsCorrection(today)) {
            // The device date changed while the sheet was open. Require a second confirmation.
            if (left.needsCorrection(today)) selectDay(Type.Left, today)
            if (right.needsCorrection(today)) selectDay(Type.Right, today)
            state.update { it.copy(failed = true) }
            return
        }
        val pair = LensPair(
            Lens(Type.Left, left.duration, left.start),
            Lens(Type.Right, right.duration, right.start),
            isActive = true, id = pairId
        )
        write {
            if (editing) lenses.editActivePair(pair)
            else lenses.addPair(pair, requireNotNull(handle.get<Long>("latestPairId")))
        }
    }

    fun requestRemoval() {
        val current = state.value
        if (!editing || !current.ready || current.busy || current.confirmingRemoval) return
        state.value = current.copy(confirmingRemoval = true, failed = false)
    }

    fun cancelRemoval() {
        val current = state.value
        if (!current.confirmingRemoval || current.busy) return
        state.value = current.copy(confirmingRemoval = false, failed = false)
    }

    fun confirmRemoval() {
        if (!editing || !state.value.confirmingRemoval) return
        write { lenses.deactivateActiveLenses(pairId) }
    }

    // Both operations must target the original pair and share the same in-flight guard.
    private fun write(operation: suspend () -> Boolean) {
        val current = state.value
        if (!current.ready || current.busy) return
        state.value = current.copy(saving = true, failed = false)
        viewModelScope.launch {
            var stale = false
            val success = attemptWrite(LogEvent.LENSES_WRITE) {
                stale = !operation()
                !stale
            }
            state.update {
                it.copy(
                    saving = false,
                    saved = success,
                    failed = !success && !stale,
                    stale = stale,
                    confirmingRemoval = it.confirmingRemoval && !stale
                )
            }
        }
    }
}
