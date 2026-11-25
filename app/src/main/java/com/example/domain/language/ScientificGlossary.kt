package com.example.domain.language

import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Extensible Medical & Scientific Terminology Glossary for ScholarAI.
 *
 * Design principles:
 *  - NEVER overwrites or erases the original scientific term in displayed academic text.
 *  - Supplies accurate Arabic equivalents, controlled Arabic phonetic guides (when English TTS
 *    is unavailable), and domain usage context.
 *  - Supports runtime extensibility via [registerTerm] for custom user/subject glossaries.
 */
object ScientificGlossary {

    private val coreEntries: List<ScientificTermEntry> = listOf(
        // Neuroanatomy & Physiology
        ScientificTermEntry(
            originalTerm = "Central Nervous System",
            approvedArabicTranslation = "الجهاز العصبي المركزي",
            phoneticPronunciationAr = "سِنْتْرَال نِيرْفَس سِسْتِم",
            usageContext = "Anatomy & Physiology: consists of the brain and spinal cord",
            category = "Neuroscience",
            aliases = listOf("CNS")
        ),
        ScientificTermEntry(
            originalTerm = "Peripheral Nervous System",
            approvedArabicTranslation = "الجهاز العصبي المحيطي",
            phoneticPronunciationAr = "بِيرِيفِرَال نِيرْفَس سِسْتِم",
            usageContext = "Anatomy & Physiology: nerves outside the brain and spinal cord",
            category = "Neuroscience",
            aliases = listOf("PNS")
        ),
        ScientificTermEntry(
            originalTerm = "Autonomic Nervous System",
            approvedArabicTranslation = "الجهاز العصبي الذاتي",
            phoneticPronunciationAr = "أُوتُونُومِك نِيرْفَس سِسْتِم",
            usageContext = "Physiology: involuntary regulation of visceral organs",
            category = "Neuroscience",
            aliases = listOf("ANS")
        ),
        ScientificTermEntry(
            originalTerm = "Spinal Cord",
            approvedArabicTranslation = "الحبل الشوكي",
            phoneticPronunciationAr = "سْبَايْنَال كُورْد",
            usageContext = "Neuroanatomy: main neural pathway connecting the brain and body",
            category = "Neuroscience"
        ),
        ScientificTermEntry(
            originalTerm = "Brain",
            approvedArabicTranslation = "الدماغ",
            phoneticPronunciationAr = "بْرَيْن",
            usageContext = "Neuroanatomy: primary control organ of the central nervous system",
            category = "Neuroscience"
        ),
        ScientificTermEntry(
            originalTerm = "Neurotransmitters",
            approvedArabicTranslation = "النواقل العصبية",
            phoneticPronunciationAr = "نِيُورُوتْرَانْزْمِتَرْز",
            usageContext = "Neuroscience: chemical messengers transmitting signals across synapses",
            category = "Neuroscience",
            aliases = listOf("Neurotransmitter")
        ),
        ScientificTermEntry(
            originalTerm = "Action Potential",
            approvedArabicTranslation = "جهد الفعل",
            phoneticPronunciationAr = "أَكْشِن بُوتِنْشَال",
            usageContext = "Neurophysiology: rapid electrical impulse along an axon",
            category = "Neuroscience"
        ),
        ScientificTermEntry(
            originalTerm = "Neuron",
            approvedArabicTranslation = "العصبون",
            phoneticPronunciationAr = "نِيُورُون",
            usageContext = "Neurobiology: specialized excitable nerve cell",
            category = "Neuroscience",
            aliases = listOf("Neurons")
        ),
        ScientificTermEntry(
            originalTerm = "Synapse",
            approvedArabicTranslation = "المشبك العصبي",
            phoneticPronunciationAr = "سَايْنَابْس",
            usageContext = "Neurobiology: junction between two neurons",
            category = "Neuroscience",
            aliases = listOf("Synapses")
        ),
        ScientificTermEntry(
            originalTerm = "Homeostasis",
            approvedArabicTranslation = "الاستتباب",
            phoneticPronunciationAr = "هُومِيُوسْتَيْسِس",
            usageContext = "Physiology: maintenance of stable internal physiological conditions",
            category = "Physiology"
        ),

        // Cell & Molecular Biology
        ScientificTermEntry(
            originalTerm = "Mitochondria",
            approvedArabicTranslation = "الميتوكوندريا",
            phoneticPronunciationAr = "مَايْتُوكُونْدْرِيَا",
            usageContext = "Cell Biology: organelles producing ATP via cellular respiration",
            category = "Cell Biology",
            aliases = listOf("Mitochondrion")
        ),
        ScientificTermEntry(
            originalTerm = "Endoplasmic Reticulum",
            approvedArabicTranslation = "الشبكة الإندوبلازمية",
            phoneticPronunciationAr = "إِنْدُوبْلَازْمِك رِيتِيكْيُولَم",
            usageContext = "Cell Biology: membranous network for protein and lipid synthesis",
            category = "Cell Biology"
        ),
        ScientificTermEntry(
            originalTerm = "Golgi Apparatus",
            approvedArabicTranslation = "جهاز غولجي",
            phoneticPronunciationAr = "غُولْجِي أَبَارَاتَس",
            usageContext = "Cell Biology: modifies, sorts, and packages proteins",
            category = "Cell Biology"
        ),
        ScientificTermEntry(
            originalTerm = "Cell Membrane",
            approvedArabicTranslation = "الغشاء الخلوي",
            phoneticPronunciationAr = "سِل مِمْبْرَيْن",
            usageContext = "Cell Biology: selectively permeable phospholipid bilayer",
            category = "Cell Biology",
            aliases = listOf("Plasma Membrane")
        ),
        ScientificTermEntry(
            originalTerm = "Ribosomes",
            approvedArabicTranslation = "الرايبوسومات",
            phoneticPronunciationAr = "رَايْبُوسُومْز",
            usageContext = "Molecular Biology: sites of protein synthesis",
            category = "Cell Biology",
            aliases = listOf("Ribosome")
        ),
        ScientificTermEntry(
            originalTerm = "Cytoplasm",
            approvedArabicTranslation = "السيتوبلازم",
            phoneticPronunciationAr = "سَايْتُوبْلَازْم",
            usageContext = "Cell Biology: intracellular fluid and organelles outside the nucleus",
            category = "Cell Biology"
        ),
        ScientificTermEntry(
            originalTerm = "Nucleus",
            approvedArabicTranslation = "النواة",
            phoneticPronunciationAr = "نِيُوكْلِيَس",
            usageContext = "Cell Biology & Physics: genetic control center of eukaryotic cells or atomic core",
            category = "Cell Biology"
        ),
        ScientificTermEntry(
            originalTerm = "Cellular Respiration",
            approvedArabicTranslation = "التنفس الخلوي",
            phoneticPronunciationAr = "سِلْيُولَر رِسْبِيرَيْشِن",
            usageContext = "Biochemistry: metabolic conversion of glucose to ATP",
            category = "Biochemistry"
        ),
        ScientificTermEntry(
            originalTerm = "Photosynthesis",
            approvedArabicTranslation = "البناء الضوئي",
            phoneticPronunciationAr = "فُوتُوسِنْثِسِس",
            usageContext = "Plant Biology: conversion of light energy into chemical energy",
            category = "Biology"
        ),
        ScientificTermEntry(
            originalTerm = "Deoxyribonucleic Acid",
            approvedArabicTranslation = "الحمض النووي الريبوزي منقوص الأكسجين",
            phoneticPronunciationAr = "دِي إِنْ إيه",
            usageContext = "Genetics: hereditary genetic molecule",
            category = "Genetics",
            aliases = listOf("DNA")
        ),
        ScientificTermEntry(
            originalTerm = "Ribonucleic Acid",
            approvedArabicTranslation = "الحمض النووي الريبوزي",
            phoneticPronunciationAr = "آر إِنْ إيه",
            usageContext = "Genetics: nucleic acid involved in transcription and translation",
            category = "Genetics",
            aliases = listOf("RNA")
        ),
        ScientificTermEntry(
            originalTerm = "Messenger RNA",
            approvedArabicTranslation = "الحمض النووي الريبوزي الرسول",
            phoneticPronunciationAr = "إِمْ آر إِنْ إيه",
            usageContext = "Molecular Biology: carries coding sequence from DNA to ribosomes",
            category = "Genetics",
            aliases = listOf("mRNA")
        ),
        ScientificTermEntry(
            originalTerm = "Adenosine Triphosphate",
            approvedArabicTranslation = "الأدينوسين ثلاثي الفوسفات",
            phoneticPronunciationAr = "إيه تِي بِي",
            usageContext = "Biochemistry: primary energy currency of the cell",
            category = "Biochemistry",
            aliases = listOf("ATP")
        ),
        ScientificTermEntry(
            originalTerm = "Enzyme",
            approvedArabicTranslation = "الإنزيم",
            phoneticPronunciationAr = "إِنْزَايْم",
            usageContext = "Biochemistry: biological protein catalyst",
            category = "Biochemistry",
            aliases = listOf("Enzymes")
        ),
        ScientificTermEntry(
            originalTerm = "Hemoglobin",
            approvedArabicTranslation = "الهيموغلوبين",
            phoneticPronunciationAr = "هِيمُوغْلُوبِين",
            usageContext = "Hematology: oxygen-carrying protein in red blood cells",
            category = "Medicine"
        ),
        ScientificTermEntry(
            originalTerm = "Antibodies",
            approvedArabicTranslation = "الأجسام المضادة",
            phoneticPronunciationAr = "أَنْتِيبُودِيز",
            usageContext = "Immunology: immunoglobulins that neutralize pathogens",
            category = "Immunology",
            aliases = listOf("Antibody")
        ),
        ScientificTermEntry(
            originalTerm = "Osmosis",
            approvedArabicTranslation = "الأسموزية",
            phoneticPronunciationAr = "أُوزْمُوسِس",
            usageContext = "Biology & Chemistry: water diffusion across a semipermeable membrane",
            category = "Biology"
        ),
        ScientificTermEntry(
            originalTerm = "Diffusion",
            approvedArabicTranslation = "الانتشار",
            phoneticPronunciationAr = "دِفْيُوجِن",
            usageContext = "Biology & Physics: net movement from high to low concentration",
            category = "Biology"
        ),
        ScientificTermEntry(
            originalTerm = "Mitosis",
            approvedArabicTranslation = "الانقسام المتساوي",
            phoneticPronunciationAr = "مَايْتُوسِس",
            usageContext = "Cell Biology: somatic nuclear division producing identical daughter cells",
            category = "Biology"
        ),
        ScientificTermEntry(
            originalTerm = "Meiosis",
            approvedArabicTranslation = "الانقسام المنصف",
            phoneticPronunciationAr = "مَايُوسِس",
            usageContext = "Genetics: reduction division producing haploid gametes",
            category = "Biology"
        ),
        ScientificTermEntry(
            originalTerm = "Metabolism",
            approvedArabicTranslation = "الأيض",
            phoneticPronunciationAr = "مِيتَابُولِزْم",
            usageContext = "Biochemistry: sum of catabolic and anabolic cellular reactions",
            category = "Biochemistry"
        ),
        ScientificTermEntry(
            originalTerm = "Cardiovascular System",
            approvedArabicTranslation = "الجهاز القلبي الوعائي",
            phoneticPronunciationAr = "كَارْدِيُوفَاسْكْيُولَر سِسْتِم",
            usageContext = "Medicine: heart, blood vessels, and blood circulation",
            category = "Medicine"
        ),
        ScientificTermEntry(
            originalTerm = "Blood Pressure",
            approvedArabicTranslation = "ضغط الدم",
            phoneticPronunciationAr = "بْلَد بْرِشَر",
            usageContext = "Clinical Medicine: arterial force measured in mmHg",
            category = "Medicine"
        ),
        ScientificTermEntry(
            originalTerm = "Electrocardiogram",
            approvedArabicTranslation = "تخطيط كهربائية القلب",
            phoneticPronunciationAr = "إِلِكْتْرُوكَارْدِيُوغْرَام",
            usageContext = "Cardiology: electrical tracing of cardiac activity",
            category = "Medicine",
            aliases = listOf("ECG", "EKG")
        ),
        ScientificTermEntry(
            originalTerm = "Magnetic Resonance Imaging",
            approvedArabicTranslation = "التصوير بالرنين المغناطيسي",
            phoneticPronunciationAr = "إِمْ آر آي",
            usageContext = "Radiology: non-invasive diagnostic imaging modality",
            category = "Medicine",
            aliases = listOf("MRI")
        ),

        // Chemistry & Physics
        ScientificTermEntry(
            originalTerm = "Thermodynamics",
            approvedArabicTranslation = "الديناميكا الحرارية",
            phoneticPronunciationAr = "ثِيرْمُودَايْنَامِكْس",
            usageContext = "Physics & Chemistry: study of heat, work, energy, and entropy",
            category = "Physics"
        ),
        ScientificTermEntry(
            originalTerm = "Kinetic Energy",
            approvedArabicTranslation = "الطاقة الحركية",
            phoneticPronunciationAr = "كَايْنِتِك إِنِيرْجِي",
            usageContext = "Physics: energy possessed by a body due to motion",
            category = "Physics"
        ),
        ScientificTermEntry(
            originalTerm = "Potential Energy",
            approvedArabicTranslation = "طاقة الوضع",
            phoneticPronunciationAr = "بُوتِنْشَال إِنِيرْجِي",
            usageContext = "Physics: stored energy based on position or configuration",
            category = "Physics"
        ),
        ScientificTermEntry(
            originalTerm = "Electromagnetism",
            approvedArabicTranslation = "الكهرومغناطيسية",
            phoneticPronunciationAr = "إِلِكْتْرُومَاغْنِتِزْم",
            usageContext = "Physics: interaction between electric and magnetic fields",
            category = "Physics"
        ),
        ScientificTermEntry(
            originalTerm = "Catalyst",
            approvedArabicTranslation = "العامل الحفاز",
            phoneticPronunciationAr = "كَاتَالِسْت",
            usageContext = "Chemistry: lowers activation energy without being consumed",
            category = "Chemistry"
        ),
        ScientificTermEntry(
            originalTerm = "Polymerization",
            approvedArabicTranslation = "البلمرة",
            phoneticPronunciationAr = "بُولِيمَرَايْزَيْشِن",
            usageContext = "Chemistry: joining monomers into polymer chains",
            category = "Chemistry"
        ),
        ScientificTermEntry(
            originalTerm = "Covalent Bond",
            approvedArabicTranslation = "الرابطة التساهمية",
            phoneticPronunciationAr = "كُوفَيْلِنْت بُونْد",
            usageContext = "Chemistry: chemical bond formed by electron sharing",
            category = "Chemistry"
        ),
        ScientificTermEntry(
            originalTerm = "Ionic Bond",
            approvedArabicTranslation = "الرابطة الأيونية",
            phoneticPronunciationAr = "أَيُونِك بُونْد",
            usageContext = "Chemistry: electrostatic attraction between oppositely charged ions",
            category = "Chemistry"
        )
    )

    private val customEntries = ConcurrentHashMap<String, ScientificTermEntry>()

    private fun normalizeKey(raw: String): String =
        raw.trim().replace(Regex("\\s+"), " ").lowercase(Locale.ROOT)

    /**
     * Registers or updates a domain term at runtime so subjects can expand the glossary dynamically.
     */
    fun registerTerm(entry: ScientificTermEntry) {
        if (entry.originalTerm.isBlank()) return
        customEntries[normalizeKey(entry.originalTerm)] = entry
    }

    fun unregisterCustomTerm(originalTerm: String) {
        customEntries.remove(normalizeKey(originalTerm))
    }

    fun clearCustomTerms() {
        customEntries.clear()
    }

    fun allEntries(): List<ScientificTermEntry> {
        val merged = LinkedHashMap<String, ScientificTermEntry>()
        coreEntries.forEach { merged[normalizeKey(it.originalTerm)] = it }
        customEntries.forEach { (k, v) -> merged[k] = v }
        return merged.values.toList()
    }

    /**
     * Exact case-insensitive lookup against both primary terms and aliases.
     */
    fun lookup(term: String): ScientificTermEntry? {
        val key = normalizeKey(term)
        if (key.isEmpty()) return null
        val entries = allEntries()
        return entries.firstOrNull { normalizeKey(it.originalTerm) == key }
            ?: entries.firstOrNull { entry -> entry.aliases.any { normalizeKey(it) == key } }
    }

    /**
     * Finds all glossary terms occurring in [text], ordered by first occurrence.
     * Matches longest multi-word terms first so "Central Nervous System" is not shadowed by shorter fragments.
     */
    fun findTermsInText(text: String): List<SpecialTermTreatment> {
        if (text.isBlank()) return emptyList()
        val entriesSorted = allEntries().sortedByDescending { it.originalTerm.length }
        val found = mutableListOf<Pair<Int, SpecialTermTreatment>>()
        val seenKeys = mutableSetOf<String>()

        for (entry in entriesSorted) {
            val candidates = listOf(entry.originalTerm) + entry.aliases
            var earliestIdx = Int.MAX_VALUE
            for (cand in candidates) {
                if (cand.isBlank()) continue
                val regex = Regex("""(?i)(?<![A-Za-z0-9])${Regex.escape(cand)}(?![A-Za-z0-9])""")
                val match = regex.find(text)
                if (match != null && match.range.first < earliestIdx) {
                    earliestIdx = match.range.first
                }
            }
            // Also detect when the approved Arabic term appears directly in Arabic prose
            if (earliestIdx == Int.MAX_VALUE && entry.approvedArabicTranslation.length >= 4) {
                val arIdx = text.indexOf(entry.approvedArabicTranslation)
                if (arIdx >= 0) earliestIdx = arIdx
            }
            if (earliestIdx != Int.MAX_VALUE) {
                val normKey = normalizeKey(entry.originalTerm)
                if (seenKeys.add(normKey)) {
                    found.add(
                        earliestIdx to SpecialTermTreatment(
                            originalTerm = entry.originalTerm,
                            approvedArabicTranslation = entry.approvedArabicTranslation,
                            spokenFormAr = entry.approvedArabicTranslation.ifBlank { entry.phoneticPronunciationAr },
                            spokenFormEn = entry.originalTerm,
                            usageContext = entry.usageContext
                        )
                    )
                }
            }
        }
        return found.sortedBy { it.first }.map { it.second }
    }

    /**
     * Generates a compact glossary hint block for prompts when source text matches known terms.
     */
    fun buildPromptGlossaryHint(sampleText: String, maxItems: Int = 8): String {
        val matched = if (sampleText.isNotBlank()) findTermsInText(sampleText).take(maxItems) else emptyList()
        if (matched.isEmpty()) return ""
        val lines = matched.joinToString("\n") { t ->
            "- ${t.originalTerm} = ${t.approvedArabicTranslation} (${t.usageContext})"
        }
        return """
            APPROVED SCIENTIFIC TERMINOLOGY REFERENCE (preserve original English terms accurately; do NOT distort):
            $lines
        """.trimIndent()
    }
}
