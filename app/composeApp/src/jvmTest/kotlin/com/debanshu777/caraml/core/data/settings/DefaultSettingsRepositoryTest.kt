package com.debanshu777.caraml.core.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.debanshu777.caraml.core.recommendation.OptimizationPriority
import com.debanshu777.caraml.core.recommendation.RecommendationProfile
import com.debanshu777.caraml.core.recommendation.RiskTolerance
import com.debanshu777.caraml.core.settings.AppSettings
import com.debanshu777.caraml.core.settings.KvQuantPreset
import com.debanshu777.caraml.features.settings.presentation.PrivacyAction
import com.debanshu777.caraml.features.settings.presentation.PrivacyChange
import com.debanshu777.caraml.features.settings.presentation.PrivacyStatus
import com.debanshu777.caraml.features.settings.presentation.SettingsViewModel
import java.nio.file.Files
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.test.runTest
import okio.Path.Companion.toPath
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlin.test.assertSame
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DefaultSettingsRepositoryTest {
    @Test
    fun legacyHistoryMigratesDisplayFieldsOffTheCallerThreadAndKeepsOtherPreferences() = runTest {
        val fixture = fixture()
        val key = stringPreferencesKey("modelhub_recently_viewed_models")
        fixture.store.edit { prefs ->
            prefs[stringPreferencesKey("system_prompt")] = "Keep me"
            prefs[key] = """[{"mode":"LanguageModels","detail":{"modelId":"Org/Model","author":"Org","pipeline_tag":"text-generation","gguf":{"total":7000000000},"downloads":123,"likes":9,"siblings":[{"rfilename":"large-repository-file.gguf"}],"config":{"architectures":["Unused"]}}}]"""
        }
        fixture.store.transformThreads.clear()
        val caller = Thread.currentThread().name

        val history = fixture.repository.getRecentlyViewedModels().first()

        assertEquals(listOf(RecentlyViewedModel(RecentModelKind.Text, "Org/Model", "Org", "text-generation", 7_000_000_000L, 123, 9)), history)
        val compact = fixture.store.data.first()[key].orEmpty()
        assertTrue(compact.contains("\"version\":1"))
        assertTrue(compact.contains("\"mode\":\"LanguageModels\""))
        assertFalse(compact.contains("siblings") || compact.contains("config") || compact.contains("\"detail\""))
        assertTrue(fixture.store.transformThreads.isNotEmpty())
        assertTrue(fixture.store.transformThreads.all { it != caller }, "Migration serialization must not use the collecting thread")
        assertEquals("Keep me", fixture.repository.getSettings().first().systemPrompt)

        fixture.store.transformThreads.clear()
        fixture.repository.recordRecentlyViewedModel(history.single().copy(likes = 10))
        assertTrue(fixture.store.transformThreads.all { it != caller }, "Visit serialization must not use the calling thread")
        assertEquals(10, fixture.repository.getRecentlyViewedModels().first().single().likes)
    }

    @Test
    fun aVisitCommittedDuringLegacyReadMigrationIsNotOverwritten() = runTest {
        val fixture = fixture()
        val key = stringPreferencesKey("modelhub_recently_viewed_models")
        fixture.store.edit { it[key] = """[{"mode":"DiffusionImage","detail":{"id":"org/old"}}]""" }
        val migrationStarted = CompletableDeferred<Unit>()
        val releaseMigration = CompletableDeferred<Unit>()
        val intercept = object : DataStore<Preferences> {
            override val data = fixture.store.data
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
                migrationStarted.complete(Unit)
                releaseMigration.await()
                return fixture.store.updateData(transform)
            }
        }
        val migration = async { DefaultSettingsRepository(intercept).getRecentlyViewedModels().first() }
        try {
            migrationStarted.await()
            val newer = RecentlyViewedModel(RecentModelKind.Video, "org/new")
            fixture.repository.recordRecentlyViewedModel(newer)
            releaseMigration.complete(Unit)
            migration.await()
            assertEquals(listOf("org/new", "org/old"), fixture.repository.getRecentlyViewedModels().first().map { it.modelId })
        } finally {
            releaseMigration.complete(Unit)
        }
    }

    @Test
    fun queuedVisitsCannotRepopulateClearedHistoryOrReplaceNewerVisits() = runTest {
        val fixture = fixture()
        val repository = fixture.repository
        val beforeClear = repository.recentViewsVersion
        val release = CompletableDeferred<Unit>()
        val delayed = async {
            release.await()
            repository.recordRecentlyViewedModel(RecentlyViewedModel(RecentModelKind.Text, "org/old"), beforeClear)
        }
        assertTrue(repository.clearRecentlyViewedModels())
        val next = RecentlyViewedModel(RecentModelKind.Text, "org/new")
        repository.recordRecentlyViewedModel(next)
        release.complete(Unit)
        delayed.await()
        assertEquals(listOf(next), repository.getRecentlyViewedModels().first())
    }

    @Test
    fun aFailedClearKeepsAcceptingPendingVisits() = runTest {
        val fixture = fixture()
        var fail = true
        val store = object : DataStore<Preferences> by fixture.store {
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
                if (fail) error("Write failed")
                return fixture.store.updateData(transform)
            }
        }
        val repository = DefaultSettingsRepository(store)
        val version = repository.recentViewsVersion
        assertFailsWith<IllegalStateException> { repository.clearRecentlyViewedModels() }
        assertSame(version, repository.recentViewsVersion)
        fail = false
        val visit = RecentlyViewedModel(RecentModelKind.Text, "org/pending")
        repository.recordRecentlyViewedModel(visit, version)
        assertEquals(listOf(visit), repository.getRecentlyViewedModels().first())
    }

    @Test
    fun clearingBothKeysInOneEditWinsAgainstAnInFlightLegacyMigration() = runTest {
        val fixture = fixture()
        val key = stringPreferencesKey("modelhub_recently_viewed_models")
        val recovery = stringPreferencesKey("modelhub_recently_viewed_models_recovery")
        fixture.store.edit {
            it[key] = """[{"mode":"DiffusionImage","detail":{"id":"org/old"}}]"""
            it[recovery] = "old recovery data"
            it[stringPreferencesKey("system_prompt")] = "Keep this"
        }
        fixture.store.updateCount = 0
        val intercept = object : DataStore<Preferences> {
            override val data = fixture.store.data
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
                // The reader has decoded the original snapshot but hasn't persisted its migration yet.
                assertTrue(fixture.repository.clearRecentlyViewedModels())
                assertEquals(1, fixture.store.updateCount)
                return fixture.store.updateData(transform)
            }
        }
        assertTrue(DefaultSettingsRepository(intercept).getRecentlyViewedModels().first().isEmpty())
        val preferences = fixture.store.data.first()
        assertNull(preferences[key])
        assertNull(preferences[recovery])
        assertEquals("Keep this", fixture.repository.getSettings().first().systemPrompt)
        val next = RecentlyViewedModel(RecentModelKind.Text, "org/next")
        fixture.repository.recordRecentlyViewedModel(next)
        assertEquals(listOf(next), fixture.repository.getRecentlyViewedModels().first())
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun privacyActionsReportFailuresAllowRetryAndDoNotClearEachOther() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val fixture = fixture()
            val visit = RecentlyViewedModel(RecentModelKind.Text, "org/model")
            fixture.repository.recordRecentlyViewedModel(visit)
            var attempts = 0
            val viewModel = SettingsViewModel(fixture.repository, resetCalibration = { ++attempts > 1 })
            viewModel.confirmPrivacyAction(PrivacyAction.Performance)
            viewModel.confirmPrivacyAction(PrivacyAction.RecentViews)
            assertEquals(PrivacyChange(PrivacyAction.Performance, PrivacyStatus.Working), viewModel.privacyChange.value)
            advanceUntilIdle()
            assertEquals(PrivacyChange(PrivacyAction.Performance, PrivacyStatus.Failed), viewModel.privacyChange.value)
            viewModel.confirmPrivacyAction(PrivacyAction.Performance)
            advanceUntilIdle()
            assertEquals(PrivacyChange(PrivacyAction.Performance, PrivacyStatus.Complete), viewModel.privacyChange.value)
            assertEquals(listOf(visit), fixture.repository.getRecentlyViewedModels().first())
            viewModel.confirmPrivacyAction(PrivacyAction.RecentViews)
            val result = viewModel.privacyChange.first { it?.status != PrivacyStatus.Working }
            assertEquals(PrivacyChange(PrivacyAction.RecentViews, PrivacyStatus.Complete), result)
            assertTrue(fixture.repository.getRecentlyViewedModels().first().isEmpty())
            assertEquals(2, attempts)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun explicitVisitRepairsUnreadableHistoryAndPreservesFirstOriginal() = runTest {
        val fixture = fixture()
        val key = stringPreferencesKey("modelhub_recently_viewed_models")
        for (encoded in listOf("{broken", """{"version":99,"models":[]}""")) {
            fixture.store.edit { it[key] = encoded }
            assertTrue(fixture.repository.getRecentlyViewedModels().first().isEmpty())
            assertEquals(encoded, fixture.store.data.first()[key], "Reading does not rewrite an unreadable value")
            fixture.repository.recordRecentlyViewedModel(RecentlyViewedModel(RecentModelKind.Text, "org/new"))
            assertEquals(listOf("org/new"), fixture.repository.getRecentlyViewedModels().first().map { it.modelId })
            assertEquals("{broken", fixture.store.data.first()[stringPreferencesKey("modelhub_recently_viewed_models_recovery")])
        }
    }

    @Test
    fun unknownPreferenceNamesFallBackToBalanced() = runTest {
        val fixture = fixture()
        fixture.store.edit { preferences ->
            preferences[stringPreferencesKey("model_risk_tolerance")] = "REMOVED_VALUE"
            preferences[stringPreferencesKey("model_optimization_priority")] = "OLD_VALUE"
        }

        val settings = fixture.repository.getSettings().first()

        assertEquals(RiskTolerance.BALANCED, settings.riskTolerance)
        assertEquals(OptimizationPriority.BALANCED, settings.optimizationPriority)
    }

    @Test
    fun onboardingDefaultsToIncomplete() = runTest {
        val settings = fixture().repository.getSettings().first()

        assertFalse(settings.modelProfileOnboardingComplete)
        assertFalse(settings.recommendationCalibrationOfferComplete)
        assertEquals(RecommendationProfile(), settings.recommendationProfile)
    }

    @Test
    fun skippingCalibrationOfferPersistsOneAtomicCompletionFlag() = runTest {
        val fixture = fixture()
        fixture.store.edit { preferences ->
            preferences[stringPreferencesKey("unrelated_setting")] = "keep-me"
        }
        fixture.store.updateCount = 0

        fixture.repository.completeRecommendationCalibrationOffer()

        val preferences = fixture.store.data.first()
        assertEquals(1, fixture.store.updateCount)
        assertTrue(preferences[booleanPreferencesKey("recommendation_calibration_offer_complete")] == true)
        assertEquals("keep-me", preferences[stringPreferencesKey("unrelated_setting")])
    }

    @Test
    fun balancedDismissCompletionWritesProfileAndFlagInOneUpdate() = runTest {
        val fixture = fixture()
        fixture.store.edit { preferences ->
            preferences[stringPreferencesKey("unrelated_setting")] = "keep-me"
        }
        fixture.store.updateCount = 0

        fixture.repository.completeModelProfileOnboarding(RecommendationProfile())

        val preferences = fixture.store.data.first()
        assertEquals(1, fixture.store.updateCount)
        assertEquals("BALANCED", preferences[stringPreferencesKey("model_risk_tolerance")])
        assertEquals("BALANCED", preferences[stringPreferencesKey("model_optimization_priority")])
        assertTrue(preferences[booleanPreferencesKey("model_profile_onboarding_complete")] == true)
        assertEquals("keep-me", preferences[stringPreferencesKey("unrelated_setting")])
    }

    @Test
    fun updatingProfilePreservesUnrelatedSettings() = runTest {
        val fixture = fixture()
        fixture.repository.updateSettings {
            it.copy(
                systemPrompt = "Keep this prompt",
                temperature = 1.4f,
                kvQuantPreset = KvQuantPreset.Q8_Q8,
                useGpu = false,
            )
        }
        fixture.store.edit { preferences ->
            preferences[stringPreferencesKey("future_setting")] = "preserved"
        }
        fixture.store.updateCount = 0

        fixture.repository.updateRecommendationProfile(
            RecommendationProfile(
                riskTolerance = RiskTolerance.EXPERIMENTAL,
                optimizationPriority = OptimizationPriority.QUALITY_CONTEXT,
            ),
        )

        val settings = fixture.repository.getSettings().first()
        val preferences = fixture.store.data.first()
        assertEquals(1, fixture.store.updateCount)
        assertEquals("Keep this prompt", settings.systemPrompt)
        assertEquals(1.4f, settings.temperature)
        assertEquals(KvQuantPreset.Q8_Q8, settings.kvQuantPreset)
        assertFalse(settings.useGpu)
        assertFalse(settings.modelProfileOnboardingComplete)
        assertEquals(RiskTolerance.EXPERIMENTAL, settings.riskTolerance)
        assertEquals(OptimizationPriority.QUALITY_CONTEXT, settings.optimizationPriority)
        assertEquals("preserved", preferences[stringPreferencesKey("future_setting")])
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun viewModelEditsUsePersistedSettingsBeforeTheUiStartsCollecting() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val fixture = fixture()
            fixture.repository.updateSettings {
                it.copy(systemPrompt = "Keep this prompt", kvQuantPreset = KvQuantPreset.Q8_Q8)
            }
            val viewModel = SettingsViewModel(fixture.repository)

            viewModel.updateUseGpu(false)
            viewModel.updateTemperature(1.4f)
            advanceUntilIdle()

            val settings = fixture.repository.getSettings().first()
            assertFalse(settings.useGpu)
            assertEquals(1.4f, settings.temperature)
            assertEquals("Keep this prompt", settings.systemPrompt)
            assertEquals(KvQuantPreset.Q8_Q8, settings.kvQuantPreset)
        } finally {
            Dispatchers.resetMain()
        }
    }

    private fun TestScope.fixture(): Fixture {
        val directory = Files.createTempDirectory("caraml-settings-test").toFile().apply {
            deleteOnExit()
        }
        val path = directory.resolve("settings.preferences_pb").apply { deleteOnExit() }
        val delegate = PreferenceDataStoreFactory.createWithPath(scope = backgroundScope) {
            path.absolutePath.toPath()
        }
        val store = RecordingPreferencesDataStore(delegate)
        return Fixture(
            store = store,
            repository = DefaultSettingsRepository(store),
        )
    }

    private data class Fixture(
        val store: RecordingPreferencesDataStore,
        val repository: DefaultSettingsRepository,
    )

    private class RecordingPreferencesDataStore(
        private val delegate: DataStore<Preferences>,
    ) : DataStore<Preferences> {
        var updateCount: Int = 0
        val transformThreads = mutableListOf<String>()

        override val data: Flow<Preferences> = delegate.data

        override suspend fun updateData(
            transform: suspend (Preferences) -> Preferences,
        ): Preferences {
            updateCount += 1
            return delegate.updateData { preferences ->
                transformThreads += Thread.currentThread().name
                transform(preferences)
            }
        }
    }
}
