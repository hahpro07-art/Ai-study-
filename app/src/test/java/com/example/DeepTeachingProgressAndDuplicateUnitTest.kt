package com.example

import com.example.core.AppPreferences
import com.example.core.SafePreferencesBackupCodec
import com.example.data.backup.BackupDatabaseSnapshot
import com.example.data.backup.BackupManifest
import com.example.data.backup.BackupSerializer
import com.example.data.backup.ConflictResolutionStrategy
import com.example.data.backup.RestoreMergeEngine
import com.example.data.local.DuplicateInfoCategory
import com.example.data.local.StudyLocalDatabase
import com.example.data.local.TeachingDuplicateInfoEntity
import com.example.data.local.TeachingLearningProgressEntity
import com.example.data.local.TeachingSectionProgressEntity
import com.example.data.local.TeachingSectionStatus
import com.example.data.local.TopicExplanationEntity
import com.example.domain.intelligence.AdjacentSectionDuplicateDetector
import com.example.domain.intelligence.DeepTeachingStructureParser
import com.example.domain.intelligence.EffectiveSectionState
import com.example.domain.intelligence.TeachingProgressResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Pure-JVM verification suite for Deep Topic Teaching:
 * - Learning Progress Tags (stopping point, single-active-per-topic, manual vs visit section states)
 * - Adjacent-Section Duplicate Detection (exact, semantic, partial, Osmosis/RBC novelty safeguard, non-adjacent isolation)
 * - Original explanation immutability & Hide Repeated Information preference persistence
 * - Cloud Backup/Restore serialization, merge, legacy v11 compatibility, and Room v11 -> v12 migration SQL validation
 */
class DeepTeachingProgressAndDuplicateUnitTest {

    private fun sampleOsmosisExplanation(): TopicExplanationEntity {
        val sec0 = """
            ## Section 1: Fundamentals of Osmosis
            ### Definition of Osmosis
            Osmosis is the passive net movement of water molecules across a selectively permeable membrane from a region of lower solute concentration to a region of higher solute concentration.

            ### Driving Force
            Water moves down its own concentration gradient until osmotic equilibrium is reached across both sides of the membrane.
        """.trimIndent()

        val sec1 = """
            ## Section 2: Osmosis in Red Blood Cells
            ### Background Recap
            Osmosis is the passive net movement of water molecules across a selectively permeable membrane from a region of lower solute concentration to a region of higher solute concentration.

            ### Paraphrased Recap
            Osmosis refers to the passive movement of water molecules across a semi-permeable membrane from low solute concentration to high solute concentration.

            ### Hypotonic & Hypertonic Effects on Erythrocytes
            In red blood cells, osmosis in a hypotonic solution causes rapid water influx, cell swelling, and hemolysis, whereas a hypertonic solution causes water efflux and crenation with membrane shrinkage.

            ### Mixed Context Block
            Water moves down its own concentration gradient across the membrane, and clinically intravenous saline is calibrated to 0.9% NaCl (308 mOsm/L) to prevent erythrocyte lysis in patients.
        """.trimIndent()

        val sec2 = """
            ## Section 3: Renal Water Reabsorption
            ### Aquaporins in the Collecting Duct
            Antidiuretic hormone (ADH) inserts aquaporin-2 water channels into the apical membrane of principal cells in the renal collecting duct, increasing water permeability and concentrating urine.

            ### Revisiting Section 1 Concept (Non-Adjacent)
            Osmosis is the passive net movement of water molecules across a selectively permeable membrane from a region of lower solute concentration to a region of higher solute concentration.
        """.trimIndent()

        val fullMd = listOf(sec0, sec1, sec2).joinToString("\n\n")
        return TopicExplanationEntity(
            explanationId = "exp_osmosis_01",
            subjectId = "subj_bio_101",
            documentId = "doc_physio_01",
            workflowType = "TOPIC",
            topicId = "topic_osmosis",
            topicQuery = "Osmosis",
            materialHash = "mat_hash_1",
            languageCode = "en",
            title = "Osmosis & Cellular Fluid Balance",
            fullMarkdown = fullMd,
            sectionsJson = "[]"
        )
    }

    @Test
    fun structureParserProducesDeterministicStableIdsWithoutAlteringMarkdown() {
        val exp = sampleOsmosisExplanation()
        val parsedA = DeepTeachingStructureParser.parse(exp)
        val parsedB = DeepTeachingStructureParser.parse(exp)

        assertEquals(3, parsedA.sections.size)
        assertEquals(parsedA.contentHash, parsedB.contentHash)
        assertEquals("sec_0", parsedA.sections[0].sectionId)
        assertEquals("sec_1", parsedA.sections[1].sectionId)
        assertEquals("sec_2", parsedA.sections[2].sectionId)
        assertEquals(parsedA.allBlocks.map { it.blockId }, parsedB.allBlocks.map { it.blockId })

        // Ensure original markdown text is preserved verbatim in parsed blocks
        val rbcBlock = parsedA.sections[1].allBlocks.first { it.markdown.contains("hemolysis") }
        assertTrue(rbcBlock.markdown.contains("crenation"))
        assertTrue(exp.fullMarkdown.contains(rbcBlock.markdown))
    }

    @Test
    fun adjacentDuplicateDetectorCatchesExactAndSemanticRepeatsWhileProtectingNewScientificInfo() {
        val exp = sampleOsmosisExplanation()
        val parsed = DeepTeachingStructureParser.parse(exp)
        val findings = AdjacentSectionDuplicateDetector.analyze(parsed, exp.subjectId)
        val byBlockId = findings.associateBy { it.currentBlockId }

        val sec1Blocks = parsed.sections[1].allBlocks
        val exactBlk = sec1Blocks[0]
        val semanticBlk = sec1Blocks[1]
        val rbcNewInfoBlk = sec1Blocks[2]
        val mixedClinicalBlk = sec1Blocks[3]

        // 1. Exact duplicate in Section 2 repeating Section 1
        val exactFinding = byBlockId[exactBlk.blockId]
        assertNotNull("Expected exact duplicate finding", exactFinding)
        assertEquals(DuplicateInfoCategory.EXACT_DUPLICATE, exactFinding!!.duplicateType)
        assertEquals("sec_0", exactFinding.originalSectionId)
        assertTrue(DuplicateInfoCategory.isAutoHideEligible(exactFinding.duplicateType, exactFinding.confidence))

        // 2. Semantically repeated definition in Section 2 repeating Section 1
        val semanticFinding = byBlockId[semanticBlk.blockId]
        assertNotNull("Expected semantic duplicate finding", semanticFinding)
        assertTrue(
            "Expected SEMANTIC_DUPLICATE or EXACT_DUPLICATE but got ${semanticFinding!!.duplicateType}",
            semanticFinding.duplicateType == DuplicateInfoCategory.SEMANTIC_DUPLICATE ||
                semanticFinding.duplicateType == DuplicateInfoCategory.EXACT_DUPLICATE
        )
        assertEquals("sec_0", semanticFinding.originalSectionId)
        assertTrue(DuplicateInfoCategory.isAutoHideEligible(semanticFinding.duplicateType, semanticFinding.confidence))

        // 3. CRITICAL SCIENTIFIC SAFEGUARD: Osmosis in Red Blood Cells (new mechanism + clinical details)
        // MUST NOT be flagged as duplicate or hidden!
        val rbcFinding = byBlockId[rbcNewInfoBlk.blockId]
        assertTrue(
            "New mechanism (Osmosis in RBCs) must never be flagged or hidden, found=$rbcFinding",
            rbcFinding == null || !DuplicateInfoCategory.isAutoHideEligible(rbcFinding.duplicateType, rbcFinding.confidence)
        )

        // 4. Mixed block with new clinical quantitative data (0.9% NaCl / 308 mOsm/L) MUST NEVER be auto-hidden!
        val mixedFinding = byBlockId[mixedClinicalBlk.blockId]
        assertTrue(
            "Block containing new clinical formula/numbers must never be auto-hidden, found=$mixedFinding",
            mixedFinding == null || !DuplicateInfoCategory.isAutoHideEligible(mixedFinding.duplicateType, mixedFinding.confidence)
        )

        // 5. Strictly ADJACENT comparison only: Section 3 compares ONLY against Section 2 (not directly against Section 1)
        val sec2RepeatBlk = parsed.sections[2].allBlocks[1]
        val sec2Finding = byBlockId[sec2RepeatBlk.blockId]
        assertNotNull(sec2Finding)
        assertEquals("sec_1", sec2Finding!!.originalSectionId)
    }

    @Test
    fun arabicAdjacentDuplicateDetectorHandlesBilingualScientificExplanations() {
        val arabicExp = TopicExplanationEntity(
            explanationId = "exp_ar_01",
            subjectId = "subj_bio_ar",
            documentId = "doc_ar_01",
            workflowType = "TOPIC",
            topicId = "topic_ar_osmosis",
            topicQuery = "الخاصية الأسموزية",
            materialHash = "mat_ar_1",
            languageCode = "ar",
            title = "الخاصية الأسموزية والتوازن الخلوي",
            fullMarkdown = """
                ## القسم الأول: مفهوم الخاصية الأسموزية
                ### التعريف العلمي
                الخاصية الأسموزية هي انتقال جزيئات الماء عبر غشاء شبه منفذ من الوسط ذي التركيز المنخفض للمذاب إلى الوسط ذي التركيز المرتفع للمذاب دون الحاجة إلى طاقة.

                ## القسم الثاني: تطبيقات الخاصية الأسموزية في خلايا الدم
                ### تذكير بالتعريف
                الخاصية الأسموزية هي انتقال جزيئات الماء عبر غشاء شبه منفذ من الوسط ذي التركيز المنخفض للمذاب إلى الوسط ذي التركيز المرتفع للمذاب دون الحاجة إلى طاقة.

                ### تأثير المحاليل المختلفة على كريات الدم الحمراء
                عند وضع كريات الدم الحمراء في محلول منخفض التوتر يدخل الماء بسرعة فتنتفخ الخلية وتنحل، بينما في المحلول مرتفع التوتر يخرج الماء فتنكمش الخلية.
            """.trimIndent(),
            sectionsJson = "[]"
        )

        val parsed = DeepTeachingStructureParser.parse(arabicExp)
        val findings = AdjacentSectionDuplicateDetector.analyze(parsed, arabicExp.subjectId)
        val byBlock = findings.associateBy { it.currentBlockId }

        val repeatBlk = parsed.sections[1].allBlocks[0]
        val newRbcBlk = parsed.sections[1].allBlocks[1]

        assertEquals(DuplicateInfoCategory.EXACT_DUPLICATE, byBlock[repeatBlk.blockId]?.duplicateType)
        assertTrue(
            "Arabic RBC application block must NOT be flagged as duplicate",
            byBlock[newRbcBlk.blockId] == null
        )
    }

    @Test
    fun learningProgressTagsPreserveSingleStoppingPointAndNeverAutoCompleteOnVisit() {
        val exp = sampleOsmosisExplanation()
        val parsed = DeepTeachingStructureParser.parse(exp)

        // Visiting section 0 only promotes NOT_STARTED -> IN_PROGRESS, NEVER COMPLETED
        val visitedSec0 = TeachingProgressResolver.buildSectionVisitUpdate(
            explanation = exp,
            sectionId = "sec_0",
            sectionTitle = parsed.sections[0].title,
            sectionIndex = 0,
            existing = null,
            nowMillis = 1000L
        )
        assertEquals(TeachingSectionStatus.IN_PROGRESS, visitedSec0.status)
        assertEquals(0L, visitedSec0.completedAtMillis)

        // Manually marking section 0 completed persists COMPLETED
        val completedSec0 = TeachingProgressResolver.buildManualSectionCompletionToggle(
            explanation = exp,
            sectionId = "sec_0",
            sectionTitle = parsed.sections[0].title,
            sectionIndex = 0,
            completed = true,
            existing = visitedSec0,
            nowMillis = 2000L
        )
        assertEquals(TeachingSectionStatus.COMPLETED, completedSec0.status)
        assertEquals(2000L, completedSec0.completedAtMillis)

        // Marking stopping point on section 1 subsection 1 saves exact IDs and preserves section 0's COMPLETED state
        val existingMap = mapOf("sec_0" to completedSec0)
        val (stop1, sec1Prog) = TeachingProgressResolver.buildStoppingPointUpdate(
            explanation = exp,
            sectionId = "sec_1",
            sectionTitle = parsed.sections[1].title,
            sectionIndex = 1,
            subsectionId = "sec_1_sub_1",
            subsectionTitle = "Paraphrased Recap",
            contentBlockId = "sec_1_sub_1_blk_0",
            positionLabel = "Section 2 • Paraphrased Recap",
            positionIndex = 3,
            existingSectionProgress = existingMap,
            nowMillis = 3000L
        )
        assertEquals(exp.explanationId, stop1.progressKey)
        assertEquals("sec_1", stop1.lastSectionId)
        assertEquals("sec_1_sub_1", stop1.lastSubsectionId)
        assertEquals("sec_1_sub_1_blk_0", stop1.lastContentBlockId)
        assertEquals(TeachingSectionStatus.IN_PROGRESS, sec1Prog.status)

        // Moving stopping point to section 2 keeps the SAME progressKey (enforcing strictly 1 active stopping point per topic)
        val (stop2, _) = TeachingProgressResolver.buildStoppingPointUpdate(
            explanation = exp,
            sectionId = "sec_2",
            sectionTitle = parsed.sections[2].title,
            sectionIndex = 2,
            subsectionId = "",
            subsectionTitle = "",
            contentBlockId = "sec_2_sub_0_blk_0",
            positionLabel = parsed.sections[2].title,
            positionIndex = 5,
            existingSectionProgress = existingMap + ("sec_1" to sec1Prog),
            nowMillis = 4000L
        )
        assertEquals(stop1.progressKey, stop2.progressKey)
        assertEquals("sec_2", stop2.lastSectionId)

        // Effective state resolution
        val secMap = mapOf("sec_0" to completedSec0, "sec_1" to sec1Prog)
        assertEquals(
            EffectiveSectionState.COMPLETED,
            TeachingProgressResolver.resolveEffectiveSectionState("sec_0", secMap["sec_0"], stop2)
        )
        assertEquals(
            EffectiveSectionState.IN_PROGRESS,
            TeachingProgressResolver.resolveEffectiveSectionState("sec_1", secMap["sec_1"], stop2)
        )
        assertEquals(
            EffectiveSectionState.LAST_STOPPING_POINT,
            TeachingProgressResolver.resolveEffectiveSectionState("sec_2", secMap["sec_2"], stop2)
        )

        val summary = TeachingProgressResolver.computeSummary(parsed.sections, secMap, stop2)
        assertEquals(3, summary.totalSections)
        assertEquals(1, summary.completedSections)
        assertEquals(33, summary.completionPercent)
    }

    @Test
    fun hideRepeatedInformationPreferenceDefaultsOffAndRoundTripsSafelyInBackupCodec() {
        val defaultPrefs = AppPreferences()
        assertFalse("Hide Repeated Information must be OFF by default", defaultPrefs.hideRepeatedInformation)

        val enabledPrefs = defaultPrefs.copy(
            hideRepeatedInformation = true,
            customGeminiApiKey = "AIzaSecretLocalKeyDoNotExport"
        )
        val exported = SafePreferencesBackupCodec.toSafeExportMap(enabledPrefs)
        assertEquals("true", exported["teaching_hide_repeated_information"])
        assertFalse(exported.values.any { it.contains("AIzaSecret") })

        val restored = SafePreferencesBackupCodec.applySafeExportMap(
            current = AppPreferences(customGeminiApiKey = "LOCAL_KEY_STAY_SAFE"),
            rawMap = exported
        )
        assertTrue(restored.hideRepeatedInformation)
        assertEquals("LOCAL_KEY_STAY_SAFE", restored.customGeminiApiKey)
    }

    @Test
    fun backupSerializerAndMergeEngineRoundTripLearningProgressAndDuplicateFindings() {
        val learningProg = TeachingLearningProgressEntity(
            progressKey = "exp_osmosis_01",
            explanationId = "exp_osmosis_01",
            subjectId = "subj_bio_101",
            documentId = "doc_physio_01",
            topicId = "topic_osmosis",
            topicTitle = "Osmosis & Cellular Fluid Balance",
            lastSectionId = "sec_1",
            lastSectionTitle = "Section 2: Osmosis in Red Blood Cells",
            lastSectionIndex = 1,
            lastSubsectionId = "sec_1_sub_2",
            lastSubsectionTitle = "Hypotonic & Hypertonic Effects",
            lastContentBlockId = "sec_1_sub_2_blk_0",
            lastPositionLabel = "Section 2 • Hypotonic Effects",
            lastPositionIndex = 4,
            updatedAtMillis = 5000L
        )
        val secProg = TeachingSectionProgressEntity(
            id = "exp_osmosis_01::sec_0",
            explanationId = "exp_osmosis_01",
            subjectId = "subj_bio_101",
            topicId = "topic_osmosis",
            sectionId = "sec_0",
            sectionTitle = "Section 1: Fundamentals",
            sectionIndex = 0,
            status = TeachingSectionStatus.COMPLETED,
            completedAtMillis = 4500L,
            lastVisitedAtMillis = 4500L,
            updatedAtMillis = 4500L
        )
        val dupFinding = TeachingDuplicateInfoEntity(
            id = "exp_osmosis_01::sec_1::sec_1_sub_0_blk_0",
            explanationId = "exp_osmosis_01",
            subjectId = "subj_bio_101",
            contentHash = "abc123def456",
            currentSectionId = "sec_1",
            currentSubsectionId = "sec_1_sub_0",
            currentBlockId = "sec_1_sub_0_blk_0",
            originalSectionId = "sec_0",
            originalSectionTitle = "Section 1: Fundamentals",
            originalSubsectionId = "sec_0_sub_0",
            originalBlockId = "sec_0_sub_0_blk_0",
            duplicateType = DuplicateInfoCategory.EXACT_DUPLICATE,
            confidence = 0.96f,
            explanation = "Exact repetition of Section 1 definition.",
            matchedExcerpt = "Osmosis is the passive net movement...",
            analysisSource = "HYBRID_LOCAL",
            updatedAtMillis = 4600L
        )

        val snapshot = BackupDatabaseSnapshot(
            dbSchemaVersion = BackupManifest.CURRENT_DB_SCHEMA_VERSION,
            firebaseUid = "uid_student_1",
            teachingLearningProgress = listOf(learningProg),
            teachingSectionProgress = listOf(secProg),
            teachingDuplicateFindings = listOf(dupFinding)
        )

        val tempFile = File.createTempFile("teaching_backup_v12_", ".json")
        try {
            BackupSerializer.writeDatabaseSnapshotToFile(snapshot, tempFile)
            val decoded = BackupSerializer.readDatabaseSnapshotFromFile(tempFile)

            assertEquals(BackupManifest.CURRENT_DB_SCHEMA_VERSION, decoded.dbSchemaVersion)
            assertTrue(decoded.dbSchemaVersion >= 12)
            assertEquals(listOf(learningProg), decoded.teachingLearningProgress)
            assertEquals(listOf(secProg), decoded.teachingSectionProgress)
            assertEquals(listOf(dupFinding), decoded.teachingDuplicateFindings)

            // Verify KEEP_NEWER merge picks newer stopping point
            val olderLocal = snapshot.copy(
                teachingLearningProgress = listOf(learningProg.copy(lastSectionId = "sec_0", updatedAtMillis = 1000L))
            )
            val merged = RestoreMergeEngine.mergeDatabaseSnapshots(
                local = olderLocal,
                remote = decoded,
                strategy = ConflictResolutionStrategy.KEEP_NEWER
            )
            assertEquals("sec_1", merged.teachingLearningProgress.single().lastSectionId)

            // Verify legacy v11 JSON without the 3 new arrays deserializes cleanly to empty lists
            val legacyV11Json = """{"dbSchemaVersion":11,"exportedAtMillis":100,"firebaseUid":"uid_1","subjects":[]}"""
            val decodedLegacy = BackupSerializer.decodeDatabaseSnapshot(legacyV11Json)
            assertEquals(11, decodedLegacy.dbSchemaVersion)
            assertTrue(decodedLegacy.teachingLearningProgress.isEmpty())
            assertTrue(decodedLegacy.teachingSectionProgress.isEmpty())
            assertTrue(decodedLegacy.teachingDuplicateFindings.isEmpty())
        } finally {
            tempFile.delete()
        }
    }

    @Test
    fun roomMigration11To12IsNonDestructiveAndCreatesAllThreeTablesAndIndices() {
        val statements = StudyLocalDatabase.MIGRATION_11_12_STATEMENTS
        assertTrue(statements.size >= 10)
        assertTrue(
            "Migration must never drop existing tables",
            statements.none { it.contains("DROP TABLE", ignoreCase = true) }
        )
        assertTrue(statements.any { it.contains("CREATE TABLE IF NOT EXISTS `teaching_learning_progress`") })
        assertTrue(statements.any { it.contains("CREATE TABLE IF NOT EXISTS `teaching_section_progress`") })
        assertTrue(statements.any { it.contains("CREATE TABLE IF NOT EXISTS `teaching_duplicate_findings`") })
        assertTrue(statements.any { it.contains("index_teaching_learning_progress_subjectId_updatedAtMillis") })
        assertTrue(statements.any { it.contains("index_teaching_section_progress_explanationId_sectionIndex") })
        assertTrue(statements.any { it.contains("index_teaching_duplicate_findings_explanationId_contentHash") })
        assertNotEquals(11, BackupManifest.CURRENT_DB_SCHEMA_VERSION)
        assertTrue(BackupManifest.CURRENT_DB_SCHEMA_VERSION >= 12)
        assertEquals(15, BackupManifest.CURRENT_DB_SCHEMA_VERSION)
    }
}
