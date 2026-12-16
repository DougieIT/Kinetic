# Kinetic refactoring handoff

## Instructions for Codex

Continue the Kinetic Android refactor **one step per turn**. Start with step 2 after checking that step 1 is present. Apply that step, show me the diff, explain the design decision briefly, then stop for my review. Continue only when I ask. If a step is already complete, verify it and skip ahead to the first unfinished step.

Keep the existing MVC-inspired design. The aim is to move misplaced logic into cohesive, independently testable Kotlin classes. Keep screen events, rendering and coordination in the Activities. Preserve observable behaviour during extraction. Leave MVVM, database schema changes and bug fixes for separate work.

- Inspect Git status, existing edits and callers before editing. Preserve my changes. Do not stage, commit, reset or push.
- Show only the current step's changes, including new files. Capture the starting contents first because the working tree may already contain previous steps.
- Use descriptive names and keep Android dependencies at the boundaries. Avoid introducing interfaces unless there is a concrete need.
- Keep replies concise. Include relevant file links, checks performed and anything unverified.

## Starting point

At handoff, HEAD was `e96ecd4` on `main`. Paths below are relative to `app/src/main/java/com/specknet/pdiotapp/`. Line numbers refer to the working tree after step 1. Use method names as the code moves.

### 1. Model configuration — implemented, unstaged

`classification/ModelConfig.kt` is untracked. It contains `NormalizationParams`, both parameter sets and the 11 activity labels. `live/LiveDataActivity.kt` and `live/SleepClassification.kt` now use that shared configuration. The sleep-specific position map remains separate. Preserve all three files. The parameters changed from FloatArray to read-only List<Float>. Git whitespace checks passed. The build for this change has not been verified.

## Remaining steps

### 2. Extract model loading

Move `LiveDataActivity.loadModelFile()` (lines 135–145) into `classification/ModelInterpreter.kt`. Inspect the existing `classification/classifier.kt` first. It already declares `ModelInterpreter`. Search for callers and adapt or rename it to avoid duplicate implementations.

Keep the live screen's asset selection, memory mapping and interpreter ownership unchanged for this step. The old helper assumes a different asset and 10 outputs, while the live model uses `TRY_2.tflite` and 11 outputs. Avoid inheriting those assumptions. Check the sleep screen for a compatible loader before sharing code. Leave normalisation and inference for the next steps.

### 3. Extract normalisation

Move `LiveDataActivity.normalize()` (lines 146–158) into `classification/ActivityClassifier.kt`. Check whether the sleep implementation is equivalent before reusing the function. Preserve the x, y, z axis order and per-axis formula `(value - mean) / std`. Verify that a reading equal to the means yields three zeros.

### 4. Extract inference and label decoding

Move `runModel()` (lines 159–182) into the classifier. Keep the existing model parameters, input shape `[1, 50, 3]`, output shape `[1, 11]`, highest-score selection and fallback label. Keep TextViews outside the classifier. Test label decoding with known scores, including a tie.

### 5. Extract the sensor window

Move the RESpeck buffer logic from `respeckListener()` (lines 187–216) into `classification/SensorWindow.kt`. Keep the latest 50 readings in order. Expose readiness and a stable snapshot. Take the snapshot on the buffer owner's thread before passing it to another thread. Verify 49, 50 and 51 samples and that later updates leave earlier snapshots unchanged.

### 6. Extract inference scheduling

Move the timing decision around lines 208–213 into `classification/ClassificationSession.kt`. Keep the full-window requirement and 2,000 ms minimum interval. Make time controllable in tests. Verify the first eligible prediction and the interval boundary at 1,999 and 2,000 ms. Keep UI and database code out of this class.

### 7. Extract prediction storage

Move record construction and insertion from `LiveDataActivity` (lines 223–247) into `history/ActivityRepository.kt`. Use the existing Room DAO in `history/ActivityHistoryManager.kt`. Preserve the user value, timestamp format and write frequency. Expose a suspending operation and leave coroutine ownership with the caller.

### 8. Route history queries through the repository

Move the query calls in `ViewHistoryActivity.barChartData()` and `piChartData()` (lines 265 and 346 onwards) behind the same repository. Preserve the date and activity filters. Keep chart types out of the repository.

### 9. Extract history calculations

Move half-hour grouping, peak-relative normalisation and activity counts into `history/ActivityAnalyser.kt`. Return plain Kotlin data. Keep chart entries, colours and rendering in the Activity. Test the 30-minute boundary, multiple activities and empty input. Flag any behaviour changes needed for empty data separately.

### 10. Isolate demo data

Move synthetic record generation from `ViewHistoryActivity.generateSyntheticDataWithTrend()` (line 384 onwards) and the DAO's sample records into a dedicated demo fixture. Preserve the existing invocation behaviour for this extraction. Switching to an explicit demo mode is a separate change.

## Verification

Run focused tests for extracted logic and `git diff --check`. Review untracked files separately. From the repository root, the Gradle commands are `./gradlew --offline :app:testDebugUnitTest` and `./gradlew --offline :app:assembleDebug`. From the app directory use `../gradlew -p ..` with the same arguments. Report permission or dependency blockers accurately. A successful build alone cannot verify predictions on a device.

## Separate follow-up work

Leave these issues for later review. The app currently runs the same model three times, uses inconsistent user identifiers and timestamp formats, populates sample history automatically, and performs inference on the UI thread. Address correctness and recording lifecycle separately from the structural changes. A ViewModel migration remains optional.
