package com.example.data.local

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.max

data class ParsedTxtQuestion(
    val number: Int,
    val questionText: String,
    val options: List<String>,
    val correctIndex: Int = -1,
    val explanation: String = "",
)

data class TxtMockTestConfig(
    val title: String = "Learn Talent CBT Mock Test",
    val examName: String = "MPPSC / SSC / General Exam",
    val durationMinutes: Int = 30,
    val positiveMarks: Double = 2.0,
    val negativeMarks: Double = 0.0,
)

data class TxtParseResult(
    val questions: List<ParsedTxtQuestion>,
    val answeredCount: Int,
    val warnings: List<String>,
)

object TxtToHtmlMockTestConverter {

    private val answerKeyHeaderRegex = Regex(
        """^(?:answer\s*key|answers|ans\s*key|उत्तर\s*कुंजी|उत्तरमाला)\s*[:\-–—]?\s*$""",
        RegexOption.IGNORE_CASE
    )

    private val answerKeyPairRegex = Regex(
        """(?:Q\.?\s*|प्र\.?\s*)?(\d{1,4})\s*[\.\)\-:=–—]\s*\(?([A-Ea-e1-5कखगघङअबसद])\)?"""
    )

    private val questionStartRegex = Regex(
        """^(?:(?:Q(?:ue(?:stion)?)?\.?\s*|प्र(?:श्न)?\.?\s*)\(?(\d{1,4})\)?[\.\):\-–—]?\s+|\(?(\d{1,4})[\.\)]\s+)(.+)$""",
        RegexOption.IGNORE_CASE
    )

    private val optionLineRegex = Regex(
        """^(\*?)\s*(?:\(([A-Ea-e1-5कखगघङअबसद])\)|([A-Ea-eकखगघङअबसद])[\.\)\-:])\s*(.+)$"""
    )

    private val answerLineRegex = Regex(
        """^(?:ans(?:wer)?|correct(?:\s+ans(?:wer)?)?|right\s+ans(?:wer)?|उत्तर|सही\s*उत्तर)\s*[:\-=–—\.]?\s*(.+)$""",
        RegexOption.IGNORE_CASE
    )

    private val explanationLineRegex = Regex(
        """^(?:exp(?:lanation)?|sol(?:ution)?|hint|note|व्याख्या|हल|विवरण)\s*[:\-=–—\.]?\s*(.*)$""",
        RegexOption.IGNORE_CASE
    )

    private val inlineOptionSplitRegex = Regex(
        """(?=(?:\s+|^)(?:\([A-Da-dकखगघअबसद]\)|[A-Da-dकखगघअबसद][\.\)])\s+)"""
    )

    fun parseTxt(rawText: String): TxtParseResult {
        val cleaned = rawText
            .removePrefix("\uFEFF")
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .trim()

        if (cleaned.isBlank()) {
            return TxtParseResult(emptyList(), 0, listOf("टेक्स्ट फ़ाइल खाली है।"))
        }

        val allLines = cleaned.lines()
        val answerKeyMap = mutableMapOf<Int, Int>()

        // Detect optional trailing Answer Key section
        var contentEndIndex = allLines.size
        for (i in allLines.indices) {
            if (answerKeyHeaderRegex.matches(allLines[i].trim())) {
                contentEndIndex = i
                val keyBlock = allLines.subList(i + 1, allLines.size).joinToString(" ")
                answerKeyPairRegex.findAll(keyBlock).forEach { match ->
                    val qNum = match.groupValues[1].toIntOrNull()
                    val optIdx = tokenToOptionIndex(match.groupValues[2])
                    if (qNum != null && optIdx >= 0) {
                        answerKeyMap[qNum] = optIdx
                    }
                }
                break
            }
        }

        val contentLines = allLines.subList(0, contentEndIndex)

        data class MutableQuestion(
            var number: Int,
            val questionLines: MutableList<String> = mutableListOf(),
            val options: MutableList<String> = mutableListOf(),
            var correctIndex: Int = -1,
            var rawAnswerText: String = "",
            val explanationLines: MutableList<String> = mutableListOf(),
            var state: String = "Q", // Q, OPT, EXP
        )

        val items = mutableListOf<MutableQuestion>()
        var current: MutableQuestion? = null
        var blankLineSeen = false

        fun finalizeCurrent() {
            val q = current ?: return
            val qText = q.questionLines.joinToString("\n").trim()
            if (qText.isNotBlank() && q.options.size >= 2) {
                items.add(q)
            }
            current = null
        }

        fun appendOption(target: MutableQuestion, rawOptText: String, leadingStar: Boolean) {
            var txt = rawOptText.trim()
            var markedCorrect = leadingStar
            val correctMarkerRegex = Regex("""(?:\s*\*$|\s*\[correct\]|\s*\(correct\)|\s*[✓✔✅])""", RegexOption.IGNORE_CASE)
            if (correctMarkerRegex.containsMatchIn(txt)) {
                markedCorrect = true
                txt = txt.replace(correctMarkerRegex, "").trim()
            }
            if (txt.isNotBlank()) {
                val idx = target.options.size
                target.options.add(txt)
                if (markedCorrect && target.correctIndex < 0) {
                    target.correctIndex = idx
                }
                target.state = "OPT"
            }
        }

        for (rawLine in contentLines) {
            val line = rawLine.trim()
            if (line.isEmpty()) {
                blankLineSeen = true
                continue
            }

            // 1. Explanation line
            val expMatch = explanationLineRegex.matchEntire(line)
            if (expMatch != null && current != null) {
                val expText = expMatch.groupValues[1].trim()
                if (expText.isNotBlank()) current!!.explanationLines.add(expText)
                current!!.state = "EXP"
                blankLineSeen = false
                continue
            }

            // 2. Answer line
            val ansMatch = answerLineRegex.matchEntire(line)
            if (ansMatch != null && current != null && current!!.options.isNotEmpty()) {
                val rawAns = ansMatch.groupValues[1].trim()
                current!!.rawAnswerText = rawAns
                val parsedIdx = parseAnswerToken(rawAns, current!!.options)
                if (parsedIdx >= 0) {
                    current!!.correctIndex = parsedIdx
                }
                blankLineSeen = false
                continue
            }

            // 3. Explicit numbered question start (only if not currently a 1)-4) numeric option inside an existing question without options)
            val qMatch = questionStartRegex.matchEntire(line)
            if (qMatch != null) {
                val num = (qMatch.groupValues[1].ifBlank { qMatch.groupValues[2] }).toIntOrNull()
                val body = qMatch.groupValues[3].trim()
                val looksLikeNumericOption = current != null &&
                    qMatch.groupValues[1].isBlank() &&
                    num != null &&
                    num in 1..5 &&
                    current!!.options.size == num - 1 &&
                    current!!.rawAnswerText.isBlank() &&
                    current!!.explanationLines.isEmpty() &&
                    !blankLineSeen

                if (looksLikeNumericOption) {
                    appendOption(current!!, body, leadingStar = false)
                    blankLineSeen = false
                    continue
                }

                finalizeCurrent()
                val nextNum = num ?: (items.size + 1)
                val mq = MutableQuestion(number = nextNum)
                // Check if inline options exist on the same line as the question
                val splitParts = splitInlineOptionsIfPresent(body)
                if (splitParts.size > 1) {
                    mq.questionLines.add(splitParts.first().trim())
                    splitParts.drop(1).forEach { seg ->
                        val om = optionLineRegex.matchEntire(seg.trim())
                        if (om != null) {
                            appendOption(mq, om.groupValues[4], om.groupValues[1] == "*")
                        }
                    }
                } else {
                    mq.questionLines.add(body)
                }
                current = mq
                blankLineSeen = false
                continue
            }

            // 4. Option line (supports single or inline multiple options on one line)
            val optMatch = optionLineRegex.matchEntire(line)
            if (optMatch != null && current != null) {
                val inlineParts = splitInlineOptionsIfPresent(line)
                if (inlineParts.size > 1) {
                    inlineParts.forEach { seg ->
                        val om = optionLineRegex.matchEntire(seg.trim())
                        if (om != null) {
                            appendOption(current!!, om.groupValues[4], om.groupValues[1] == "*")
                        }
                    }
                } else {
                    appendOption(current!!, optMatch.groupValues[4], optMatch.groupValues[1] == "*")
                }
                blankLineSeen = false
                continue
            }

            // 5. Unnumbered new question after a completed question + blank line
            if (current != null && blankLineSeen && current!!.options.size >= 2) {
                finalizeCurrent()
                current = MutableQuestion(number = items.size + 1).apply {
                    questionLines.add(line)
                }
                blankLineSeen = false
                continue
            }

            // 6. Start first unnumbered question or continue multi-line text
            if (current == null) {
                current = MutableQuestion(number = items.size + 1).apply {
                    questionLines.add(line)
                }
            } else {
                when (current!!.state) {
                    "EXP" -> current!!.explanationLines.add(line)
                    "OPT" -> {
                        if (current!!.options.isNotEmpty()) {
                            val lastIdx = current!!.options.lastIndex
                            current!!.options[lastIdx] = "${current!!.options[lastIdx]} $line"
                        }
                    }
                    else -> current!!.questionLines.add(line)
                }
            }
            blankLineSeen = false
        }
        finalizeCurrent()

        val warnings = mutableListOf<String>()
        val finalQuestions = items.mapIndexed { idx, mq ->
            val qNum = idx + 1
            var corr = mq.correctIndex
            if (corr !in mq.options.indices) {
                val keyIdx = answerKeyMap[mq.number] ?: answerKeyMap[qNum]
                if (keyIdx != null && keyIdx in mq.options.indices) {
                    corr = keyIdx
                }
            }
            if (corr !in mq.options.indices && mq.rawAnswerText.isNotBlank()) {
                corr = parseAnswerToken(mq.rawAnswerText, mq.options)
            }
            ParsedTxtQuestion(
                number = qNum,
                questionText = mq.questionLines.joinToString("\n").trim(),
                options = mq.options.toList(),
                correctIndex = if (corr in mq.options.indices) corr else -1,
                explanation = mq.explanationLines.joinToString("\n").trim(),
            )
        }

        val answeredCount = finalQuestions.count { it.correctIndex >= 0 }
        if (finalQuestions.isEmpty()) {
            warnings.add("कोई मान्य प्रश्न नहीं मिला। कृपया प्रश्न (1. / Q1.) और विकल्प (A) B) C) D)) वाले प्रारूप का उपयोग करें।")
        } else if (answeredCount < finalQuestions.size) {
            val missing = finalQuestions.size - answeredCount
            warnings.add("$missing प्रश्नों में 'Ans:' / 'उत्तर:' नहीं मिला — वे Practice/Unscored या नीचे Answer Key जोड़कर पूर्ण किए जा सकते हैं।")
        }

        return TxtParseResult(
            questions = finalQuestions,
            answeredCount = answeredCount,
            warnings = warnings,
        )
    }

    private fun splitInlineOptionsIfPresent(text: String): List<String> {
        val parts = inlineOptionSplitRegex.split(text).map { it.trim() }.filter { it.isNotEmpty() }
        val optionCount = parts.count { optionLineRegex.matches(it) }
        return if (optionCount >= 2) parts else listOf(text)
    }

    private fun tokenToOptionIndex(token: String): Int {
        return when (token.trim().lowercase()) {
            "a", "1", "क", "अ" -> 0
            "b", "2", "ख", "ब" -> 1
            "c", "3", "ग", "स" -> 2
            "d", "4", "घ", "द" -> 3
            "e", "5", "ङ" -> 4
            else -> -1
        }
    }

    private fun parseAnswerToken(rawAnswer: String, options: List<String>): Int {
        val trimmed = rawAnswer.trim()
        // Direct option letter/digit at start: "B", "(B)", "B)", "B. Godavari", "ख", "2"
        val leadRegex = Regex("""^\(?([A-Ea-e1-5कखगघङअबसद])\)?(?:[\.\)\s:\-]|$)""")
        val m = leadRegex.find(trimmed)
        if (m != null) {
            val idx = tokenToOptionIndex(m.groupValues[1])
            if (idx in options.indices) return idx
        }
        // Match against full option text
        val normalized = trimmed.lowercase()
        options.forEachIndexed { idx, opt ->
            if (opt.trim().lowercase() == normalized || (normalized.length >= 3 && opt.lowercase().contains(normalized))) {
                return idx
            }
        }
        return -1
    }

    fun generateStandaloneHtml(
        config: TxtMockTestConfig,
        questions: List<ParsedTxtQuestion>,
    ): String {
        val safeTitle = escapeHtml(config.title.ifBlank { "Learn Talent Mock Test" })
        val safeExam = escapeHtml(config.examName.ifBlank { "CBT Mock Examination" })
        val durationMin = max(1, config.durationMinutes)
        val posMarks = if (config.positiveMarks > 0.0) config.positiveMarks else 1.0
        val negMarks = config.negativeMarks.coerceAtLeast(0.0)

        val qArray = JSONArray()
        questions.forEach { q ->
            val obj = JSONObject()
                .put("n", q.number)
                .put("q", q.questionText)
                .put("opts", JSONArray(q.options))
                .put("ans", q.correctIndex)
                .put("exp", q.explanation)
            qArray.put(obj)
        }
        // Escape </script> safely inside embedded JSON
        val embeddedJson = qArray.toString().replace("</", "<\\/")

        // Build hidden semantic DOM mirror so Android HtmlTestJsHelper can also extract breakdown seamlessly
        val mirrorDom = buildString {
            questions.forEach { q ->
                append("""<div class="card" data-question data-mirror-q="${q.number}">""")
                append("""<p class="q-text"><strong>Q${q.number}.</strong> ${escapeHtml(q.questionText)}</p>""")
                q.options.forEachIndexed { optIdx, opt ->
                    val letter = ('A' + optIdx)
                    val isCorr = if (optIdx == q.correctIndex) """ value="1" data-correct="true"""" else """ value="0""""
                    append("""<label><input type="radio" name="mirror_q_${q.number}" id="mirror_q_${q.number}_$optIdx"$isCorr> $letter) ${escapeHtml(opt)}</label>""")
                }
                if (q.explanation.isNotBlank()) {
                    append("""<div class="explanation">${escapeHtml(q.explanation)}</div>""")
                }
                append("</div>\n")
            }
        }

        return """
<!DOCTYPE html>
<html lang="hi">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width, initial-scale=1.0">
<title>$safeTitle — LEARN TALENT CBT</title>
<style>
  :root {
    --navy: #071B3A;
    --royal: #0756C9;
    --sky: #55B8F2;
    --gold: #F5C542;
    --bg: #F3F7FD;
    --card: #FFFFFF;
    --ink: #0F2342;
    --muted: #556B8A;
    --border: #D4E2F4;
    --green: #16A34A;
    --red: #DC2626;
    --purple: #7C3AED;
  }
  * { box-sizing: border-box; }
  body {
    margin: 0;
    font-family: 'Segoe UI', 'Noto Sans Devanagari', system-ui, -apple-system, sans-serif;
    background: var(--bg);
    color: var(--ink);
    min-height: 100vh;
    display: flex;
    flex-direction: column;
  }
  .topbar {
    background: linear-gradient(135deg, var(--navy) 0%, #0C2F66 60%, var(--royal) 100%);
    color: #fff;
    padding: 12px 20px;
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 12px;
    flex-wrap: wrap;
    box-shadow: 0 4px 18px rgba(7, 27, 58, 0.22);
    position: sticky;
    top: 0;
    z-index: 30;
  }
  .brand { display: flex; align-items: center; gap: 12px; }
  .lt-badge {
    width: 40px; height: 40px; border-radius: 12px;
    background: rgba(255,255,255,0.12);
    border: 1.5px solid var(--gold);
    display: flex; align-items: center; justify-content: center;
    font-weight: 900; font-size: 16px; color: var(--gold); letter-spacing: 0.5px;
  }
  .brand h1 { margin: 0; font-size: 17px; line-height: 1.2; }
  .brand small { display: block; font-size: 11px; color: #C9E2FF; margin-top: 2px; }
  .top-controls { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; }
  .pill {
    background: rgba(255,255,255,0.14);
    border: 1px solid rgba(255,255,255,0.25);
    padding: 6px 12px; border-radius: 99px; font-size: 13px; font-weight: 700;
  }
  .timer-pill { background: var(--gold); color: var(--navy); border-color: var(--gold); font-variant-numeric: tabular-nums; }
  .mode-btn {
    background: rgba(255,255,255,0.16); color: #fff; border: 1px solid rgba(255,255,255,0.35);
    padding: 6px 12px; border-radius: 10px; cursor: pointer; font-weight: 600; font-size: 12px;
  }
  .mode-btn.active { background: var(--sky); color: var(--navy); border-color: var(--sky); }
  .submit-top-btn {
    background: #16A34A; color: #fff; border: none; padding: 8px 16px;
    border-radius: 10px; font-weight: 800; cursor: pointer; font-size: 13px;
  }
  .workspace {
    max-width: 1320px; width: 100%; margin: 18px auto; padding: 0 16px 36px;
    display: grid; grid-template-columns: minmax(0, 1fr) 310px; gap: 18px; flex: 1;
  }
  @media (max-width: 900px) {
    .workspace { grid-template-columns: 1fr; }
  }
  .panel {
    background: var(--card); border: 1px solid var(--border);
    border-radius: 18px; padding: 20px;
    box-shadow: 0 6px 20px rgba(7, 27, 58, 0.06);
  }
  .q-meta {
    display: flex; justify-content: space-between; align-items: center; gap: 8px; flex-wrap: wrap;
    border-bottom: 1px solid var(--border); padding-bottom: 12px; margin-bottom: 16px;
  }
  .q-num {
    background: #E4F0FF; color: var(--royal); font-weight: 800;
    padding: 5px 12px; border-radius: 10px; font-size: 14px;
  }
  .marks-tag { font-size: 12px; color: var(--muted); font-weight: 600; }
  .q-text-display {
    font-size: 18px; line-height: 1.6; font-weight: 600; margin: 0 0 18px;
    white-space: pre-wrap; color: var(--navy);
  }
  .options-list { display: flex; flex-direction: column; gap: 10px; }
  .opt-btn {
    display: flex; align-items: flex-start; gap: 12px; text-align: left;
    width: 100%; padding: 13px 15px; border-radius: 14px;
    border: 1.5px solid var(--border); background: #F8FBFF;
    color: var(--ink); font-size: 15px; line-height: 1.45; cursor: pointer;
    transition: all 0.14s ease;
  }
  .opt-btn:hover { border-color: var(--royal); background: #EDF5FF; }
  .opt-btn.selected { border-color: var(--royal); background: #DCEBFF; box-shadow: 0 0 0 2px rgba(7,86,201,0.16); }
  .opt-btn.correct { border-color: var(--green); background: #DCFCE7; }
  .opt-btn.wrong { border-color: var(--red); background: #FEE2E2; }
  .opt-letter {
    min-width: 28px; height: 28px; border-radius: 8px;
    background: #fff; border: 1.5px solid var(--border);
    display: flex; align-items: center; justify-content: center;
    font-weight: 800; font-size: 13px; color: var(--navy); flex-shrink: 0;
  }
  .opt-btn.selected .opt-letter { background: var(--royal); color: #fff; border-color: var(--royal); }
  .opt-btn.correct .opt-letter { background: var(--green); color: #fff; border-color: var(--green); }
  .opt-btn.wrong .opt-letter { background: var(--red); color: #fff; border-color: var(--red); }
  .exp-box {
    margin-top: 16px; padding: 14px; border-radius: 12px;
    background: #EFF6FF; border-left: 4px solid var(--royal);
    font-size: 14px; line-height: 1.55; display: none; white-space: pre-wrap;
  }
  .nav-bar {
    margin-top: 22px; padding-top: 14px; border-top: 1px solid var(--border);
    display: flex; justify-content: space-between; align-items: center; gap: 8px; flex-wrap: wrap;
  }
  .btn {
    border: 1.5px solid var(--border); background: #fff; color: var(--ink);
    padding: 10px 15px; border-radius: 12px; font-weight: 700; cursor: pointer; font-size: 13px;
  }
  .btn-primary { background: var(--royal); color: #fff; border-color: var(--royal); }
  .btn-review { background: #F3E8FF; color: var(--purple); border-color: #D8B4FE; }
  .btn-danger { background: #FEF2F2; color: var(--red); border-color: #FECACA; }
  .palette-grid {
    display: grid; grid-template-columns: repeat(5, 1fr); gap: 8px; margin: 14px 0;
    max-height: 360px; overflow-y: auto; padding-right: 4px;
  }
  .pal-btn {
    height: 38px; border-radius: 10px; border: 1.5px solid var(--border);
    background: #F1F5F9; color: var(--ink); font-weight: 700; cursor: pointer; font-size: 13px;
  }
  .pal-btn.current { outline: 2.5px solid var(--navy); outline-offset: 1px; }
  .pal-btn.answered { background: var(--green); color: #fff; border-color: var(--green); }
  .pal-btn.visited { background: #FEE2E2; color: var(--red); border-color: #FCA5A5; }
  .pal-btn.marked { background: var(--purple); color: #fff; border-color: var(--purple); }
  .legend { display: grid; grid-template-columns: 1fr 1fr; gap: 8px; font-size: 12px; color: var(--muted); }
  .legend span { display: flex; align-items: center; gap: 6px; }
  .dot { width: 12px; height: 12px; border-radius: 4px; display: inline-block; }
  .shortcut-hint {
    margin-top: 12px; padding: 10px; border-radius: 10px; background: #F8FAFC;
    border: 1px dashed var(--border); font-size: 11px; color: var(--muted); line-height: 1.5;
  }
  #resultScreen { display: none; max-width: 1080px; width: 100%; margin: 20px auto; padding: 0 16px 40px; }
  .score-hero {
    background: linear-gradient(135deg, var(--navy), var(--royal));
    color: #fff; border-radius: 22px; padding: 24px;
    display: flex; justify-content: space-between; align-items: center; flex-wrap: wrap; gap: 16px;
  }
  .stats-grid {
    display: grid; grid-template-columns: repeat(auto-fit, minmax(150px, 1fr));
    gap: 12px; margin: 16px 0;
  }
  .stat-card {
    background: #fff; border: 1px solid var(--border); border-radius: 14px; padding: 14px; text-align: center;
  }
  .stat-card b { display: block; font-size: 22px; color: var(--navy); }
  .review-card {
    background: #fff; border: 1px solid var(--border); border-radius: 14px;
    padding: 16px; margin-bottom: 12px;
  }
  #mirrorContainer { display: none !important; }
  @media print {
    .topbar, .no-print { display: none !important; }
    body { background: #fff; }
  }
</style>
</head>
<body>
  <header class="topbar">
    <div class="brand">
      <div class="lt-badge">LT</div>
      <div>
        <h1>$safeTitle</h1>
        <small>LEARN TALENT • FLT – KEY OF SUCCESS • $safeExam</small>
      </div>
    </div>
    <div class="top-controls">
      <span class="pill timer-pill" id="timerDisplay">00:00</span>
      <button type="button" class="mode-btn active" id="examModeBtn" onclick="setMode('EXAM')">Exam Mode</button>
      <button type="button" class="mode-btn" id="practiceModeBtn" onclick="setMode('PRACTICE')">Practice Mode</button>
      <button type="button" class="submit-top-btn" onclick="submitExam(false)">Submit Test</button>
    </div>
  </header>

  <main class="workspace" id="examWorkspace">
    <section class="panel">
      <div class="q-meta">
        <span class="q-num" id="qCounter">Question 1 / 1</span>
        <span class="marks-tag" id="marksTag">+$posMarks / -$negMarks</span>
      </div>
      <div class="q-text-display" id="qText"></div>
      <div class="options-list" id="optionsList"></div>
      <div class="exp-box" id="expBox"></div>
      <div class="nav-bar">
        <div style="display:flex; gap:8px; flex-wrap:wrap;">
          <button type="button" class="btn" onclick="prevQ()">← Previous</button>
          <button type="button" class="btn btn-review" id="markBtn" onclick="toggleMark()">★ Mark for Review</button>
          <button type="button" class="btn btn-danger" onclick="clearAns()">Clear</button>
        </div>
        <button type="button" class="btn btn-primary" onclick="nextQ()">Save &amp; Next →</button>
      </div>
    </section>

    <aside class="panel">
      <div style="display:flex; justify-content:space-between; align-items:center;">
        <strong>Question Palette</strong>
        <span id="progressSummary" style="font-size:12px; color:var(--royal); font-weight:700;">0 Answered</span>
      </div>
      <div class="palette-grid" id="paletteGrid"></div>
      <div class="legend">
        <span><i class="dot" style="background:var(--green)"></i> Answered</span>
        <span><i class="dot" style="background:#FCA5A5"></i> Not Answered</span>
        <span><i class="dot" style="background:var(--purple)"></i> Marked</span>
        <span><i class="dot" style="background:#CBD5E1"></i> Not Visited</span>
      </div>
      <div class="shortcut-hint">
        <strong>Laptop Shortcuts:</strong> Press <b>1-4</b> or <b>A-D</b> to select option, <b>← / →</b> to navigate, <b>M</b> to mark review.
      </div>
      <button type="button" class="submit-top-btn" style="width:100%; margin-top:14px; padding:12px;" onclick="submitExam(false)">Finish &amp; Submit Test</button>
    </aside>
  </main>

  <section id="resultScreen">
    <div class="score-hero">
      <div>
        <div style="font-size:12px; color:var(--gold); font-weight:800;">LEARN TALENT • CBT RESULT REPORT</div>
        <h2 style="margin:4px 0 6px;">$safeTitle</h2>
        <div id="resultSummaryLine" style="font-size:15px; color:#DCEBFF;"></div>
      </div>
      <div style="text-align:right;">
        <div id="bigScore" style="font-size:34px; font-weight:900; color:var(--gold);">0 / 0</div>
        <div id="bigPct" style="font-size:14px; font-weight:700;">0% Accuracy</div>
      </div>
    </div>
    <div class="stats-grid" id="statsGrid"></div>
    <div class="no-print" style="display:flex; gap:10px; flex-wrap:wrap; margin-bottom:16px;">
      <button type="button" class="btn btn-primary" onclick="window.print()">Print / Save PDF Report</button>
      <button type="button" class="btn" onclick="restartExam()">Retake Mock Test</button>
    </div>
    <div id="reviewContainer"></div>
  </section>

  <!-- Hidden DOM mirror for Android WebView CBT bridge -->
  <div id="mirrorContainer">
    $mirrorDom
  </div>

<script>
const QUESTIONS = $embeddedJson;
const CONFIG = {
  durationSec: ${durationMin * 60},
  posMarks: $posMarks,
  negMarks: $negMarks
};

let currentIdx = 0;
let mode = 'EXAM';
let submitted = false;
let remainingSec = CONFIG.durationSec;
const answers = new Array(QUESTIONS.length).fill(-1);
const visited = new Array(QUESTIONS.length).fill(false);
const marked = new Array(QUESTIONS.length).fill(false);

function formatClock(sec) {
  const s = Math.max(0, sec);
  const m = Math.floor(s / 60);
  const r = s % 60;
  return String(m).padStart(2, '0') + ':' + String(r).padStart(2, '0');
}

const timerHandle = setInterval(() => {
  if (submitted || mode === 'PRACTICE') return;
  remainingSec--;
  document.getElementById('timerDisplay').textContent = formatClock(remainingSec);
  if (remainingSec <= 0) {
    clearInterval(timerHandle);
    submitExam(true);
  }
}, 1000);

function setMode(newMode) {
  mode = newMode;
  document.getElementById('examModeBtn').classList.toggle('active', mode === 'EXAM');
  document.getElementById('practiceModeBtn').classList.toggle('active', mode === 'PRACTICE');
  renderQuestion();
}

function syncMirrorRadio(qIndex, optIdx) {
  const qNum = QUESTIONS[qIndex].n;
  const radios = document.querySelectorAll('input[name="mirror_q_' + qNum + '"]');
  radios.forEach((r, idx) => { r.checked = (idx === optIdx); });
  if (window.__ltExtractQuizSnapshot) {
    try { window.__ltExtractQuizSnapshot(); } catch (_) {}
  }
}

function selectOption(optIdx) {
  if (submitted) return;
  answers[currentIdx] = optIdx;
  syncMirrorRadio(currentIdx, optIdx);
  renderQuestion();
  renderPalette();
}

function clearAns() {
  if (submitted) return;
  answers[currentIdx] = -1;
  syncMirrorRadio(currentIdx, -1);
  renderQuestion();
  renderPalette();
}

function toggleMark() {
  marked[currentIdx] = !marked[currentIdx];
  renderQuestion();
  renderPalette();
}

function goToQ(idx) {
  if (idx < 0 || idx >= QUESTIONS.length) return;
  currentIdx = idx;
  visited[currentIdx] = true;
  renderQuestion();
  renderPalette();
}

function nextQ() { goToQ(currentIdx < QUESTIONS.length - 1 ? currentIdx + 1 : 0); }
function prevQ() { goToQ(currentIdx > 0 ? currentIdx - 1 : QUESTIONS.length - 1); }

function renderQuestion() {
  if (!QUESTIONS.length) {
    document.getElementById('qText').textContent = 'No questions found in this test.';
    return;
  }
  visited[currentIdx] = true;
  const q = QUESTIONS[currentIdx];
  document.getElementById('qCounter').textContent = 'Question ' + (currentIdx + 1) + ' / ' + QUESTIONS.length;
  document.getElementById('marksTag').textContent = '+' + CONFIG.posMarks + ' / -' + CONFIG.negMarks + (mode === 'PRACTICE' ? ' • Practice' : ' • CBT Exam');
  document.getElementById('qText').textContent = q.q;
  document.getElementById('markBtn').textContent = marked[currentIdx] ? '★ Marked' : '★ Mark for Review';

  const optsEl = document.getElementById('optionsList');
  optsEl.innerHTML = '';
  const chosen = answers[currentIdx];
  const letters = ['A', 'B', 'C', 'D', 'E'];

  q.opts.forEach((optText, idx) => {
    const btn = document.createElement('button');
    btn.type = 'button';
    btn.className = 'opt-btn';
    if (chosen === idx) btn.classList.add('selected');
    if (mode === 'PRACTICE' && chosen >= 0 && q.ans >= 0) {
      if (idx === q.ans) btn.classList.add('correct');
      else if (idx === chosen && chosen !== q.ans) btn.classList.add('wrong');
    }
    btn.onclick = () => selectOption(idx);
    btn.innerHTML = '<span class="opt-letter">' + (letters[idx] || (idx + 1)) + '</span><span>' + escapeHtmlJs(optText) + '</span>';
    optsEl.appendChild(btn);
  });

  const expBox = document.getElementById('expBox');
  if (mode === 'PRACTICE' && chosen >= 0 && (q.exp || q.ans >= 0)) {
    const corrLabel = q.ans >= 0 ? ('सही उत्तर: ' + (letters[q.ans] || (q.ans + 1)) + ') ' + (q.opts[q.ans] || '')) : '';
    expBox.textContent = [corrLabel, q.exp].filter(Boolean).join('\n');
    expBox.style.display = 'block';
  } else {
    expBox.style.display = 'none';
  }
}

function renderPalette() {
  const grid = document.getElementById('paletteGrid');
  grid.innerHTML = '';
  let answeredCount = 0;
  QUESTIONS.forEach((_, idx) => {
    if (answers[idx] >= 0) answeredCount++;
    const b = document.createElement('button');
    b.type = 'button';
    b.className = 'pal-btn';
    if (idx === currentIdx) b.classList.add('current');
    if (marked[idx]) b.classList.add('marked');
    else if (answers[idx] >= 0) b.classList.add('answered');
    else if (visited[idx]) b.classList.add('visited');
    b.textContent = idx + 1;
    b.onclick = () => goToQ(idx);
    grid.appendChild(b);
  });
  document.getElementById('progressSummary').textContent = answeredCount + ' / ' + QUESTIONS.length + ' Answered';
}

function submitExam(auto) {
  if (submitted) return;
  if (!auto && !window.LearnTalentBridge) {
    const att = answers.filter(a => a >= 0).length;
    if (!confirm('Submit test now? You attempted ' + att + ' of ' + QUESTIONS.length + ' questions.')) return;
  }
  submitted = true;
  clearInterval(timerHandle);

  let correct = 0, wrong = 0, attempted = 0;
  QUESTIONS.forEach((q, idx) => {
    if (answers[idx] >= 0) {
      attempted++;
      if (q.ans >= 0) {
        if (answers[idx] === q.ans) correct++;
        else wrong++;
      }
    }
  });
  const unattempted = QUESTIONS.length - attempted;
  const totalMarks = +(QUESTIONS.length * CONFIG.posMarks).toFixed(2);
  const scoreObtained = +Math.max(0, (correct * CONFIG.posMarks) - (wrong * CONFIG.negMarks)).toFixed(2);
  const pct = totalMarks > 0 ? +((scoreObtained / totalMarks) * 100).toFixed(1) : 0;

  document.getElementById('examWorkspace').style.display = 'none';
  document.getElementById('resultScreen').style.display = 'block';
  document.getElementById('bigScore').textContent = scoreObtained + ' / ' + totalMarks;
  document.getElementById('bigPct').textContent = pct + '% Score';
  document.getElementById('resultSummaryLine').textContent = 'Your Score: ' + scoreObtained + ' / ' + totalMarks + ' • Correct: ' + correct + ' • Wrong: ' + wrong + ' • Skipped: ' + unattempted;

  document.getElementById('statsGrid').innerHTML =
    '<div class="stat-card"><b>' + QUESTIONS.length + '</b>Total Questions</div>' +
    '<div class="stat-card"><b style="color:var(--green)">' + correct + '</b>Correct</div>' +
    '<div class="stat-card"><b style="color:var(--red)">' + wrong + '</b>Wrong</div>' +
    '<div class="stat-card"><b style="color:var(--muted)">' + unattempted + '</b>Unattempted</div>';

  const letters = ['A', 'B', 'C', 'D', 'E'];
  const rev = document.getElementById('reviewContainer');
  rev.innerHTML = '';
  QUESTIONS.forEach((q, idx) => {
    const sel = answers[idx];
    const isRight = sel >= 0 && sel === q.ans;
    const statusBadge = sel < 0 ? 'Unattempted' : (q.ans < 0 ? 'Attempted' : (isRight ? 'Correct ✓' : 'Wrong ✗'));
    const statusColor = sel < 0 ? '#64748B' : (isRight ? '#16A34A' : '#DC2626');
    const card = document.createElement('div');
    card.className = 'review-card';
    card.innerHTML =
      '<div style="display:flex; justify-content:space-between; margin-bottom:6px;">' +
      '<strong>Q' + (idx + 1) + '.</strong>' +
      '<span style="font-weight:800; color:' + statusColor + '">' + statusBadge + '</span></div>' +
      '<div style="font-weight:600; margin-bottom:8px; white-space:pre-wrap;">' + escapeHtmlJs(q.q) + '</div>' +
      '<div style="font-size:13px; color:#334155;">Your Answer: <b>' + (sel >= 0 ? (letters[sel] + ') ' + escapeHtmlJs(q.opts[sel] || '')) : 'Not Attempted') + '</b></div>' +
      (q.ans >= 0 ? '<div style="font-size:13px; color:#15803D;">Correct Answer: <b>' + letters[q.ans] + ') ' + escapeHtmlJs(q.opts[q.ans] || '') + '</b></div>' : '') +
      (q.exp ? '<div style="margin-top:8px; padding:10px; background:#EFF6FF; border-radius:8px; font-size:13px;">' + escapeHtmlJs(q.exp) + '</div>' : '');
    rev.appendChild(card);
  });

  if (window.__ltExtractQuizSnapshot) {
    try { window.__ltExtractQuizSnapshot(); } catch (_) {}
  }
  if (window.LearnTalentBridge && window.LearnTalentBridge.submitScore) {
    window.LearnTalentBridge.submitScore(scoreObtained, totalMarks, 'Score: ' + scoreObtained + ' / ' + totalMarks);
  }
}

function restartExam() {
  submitted = false;
  currentIdx = 0;
  remainingSec = CONFIG.durationSec;
  for (let i = 0; i < QUESTIONS.length; i++) {
    answers[i] = -1; visited[i] = false; marked[i] = false;
    syncMirrorRadio(i, -1);
  }
  document.getElementById('resultScreen').style.display = 'none';
  document.getElementById('examWorkspace').style.display = 'grid';
  renderQuestion();
  renderPalette();
}

function escapeHtmlJs(str) {
  return String(str || '').replace(/&/g,'&amp;').replace(/</g,'&lt;').replace(/>/g,'&gt;');
}

document.addEventListener('keydown', (e) => {
  if (submitted || e.target.tagName === 'INPUT' || e.target.tagName === 'TEXTAREA') return;
  const k = e.key.toLowerCase();
  if (k === 'arrowright') nextQ();
  else if (k === 'arrowleft') prevQ();
  else if (k === 'm') toggleMark();
  else if (k === 'x') clearAns();
  else if (['1','a'].includes(k)) selectOption(0);
  else if (['2','b'].includes(k)) selectOption(1);
  else if (['3','c'].includes(k)) selectOption(2);
  else if (['4','d'].includes(k)) selectOption(3);
});

document.getElementById('timerDisplay').textContent = formatClock(remainingSec);
renderQuestion();
renderPalette();
</script>
</body>
</html>
        """.trimIndent()
    }

    private fun escapeHtml(input: String): String =
        input
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&#39;")

    val SAMPLE_BILINGUAL_TXT: String = """
Q1. मध्य प्रदेश की राजधानी कौन सी है? (What is the capital of Madhya Pradesh?)
A) इंदौर (Indore)
B) भोपाल (Bhopal)
C) ग्वालियर (Gwalior)
D) जबलपुर (Jabalpur)
Ans: B
Explanation: भोपाल मध्य प्रदेश की राजधानी है और इसे 'झीलों का शहर' (City of Lakes) भी कहा जाता है।

Q2. भारतीय संविधान का कौन सा अनुच्छेद 'समानता के अधिकार' (Right to Equality) से संबंधित है?
A) अनुच्छेद 14 से 18
B) अनुच्छेद 19 से 22
C) अनुच्छेद 25 से 28
D) अनुच्छेद 32
Ans: A
Explanation: अनुच्छेद 14 से 18 कानून के समक्ष समानता, भेदभाव निषेध और अस्पृश्यता उन्मूलन की गारंटी देते हैं।

Q3. दक्षिण गंगा (Dakshin Ganga) किस नदी को कहा जाता है?
A) कृष्णा
B) कावेरी
C) गोदावरी
D) नर्मदा
Ans: C
Explanation: गोदावरी प्रायद्वीपीय भारत की सबसे लंबी नदी है।

Q4. बल (Force) का SI मात्रक क्या है?
A) जूल (Joule)
B) वाट (Watt)
C) न्यूटन (Newton)
D) पास्कल (Pascal)
Ans: C
Explanation: बल = द्रव्यमान × त्वरण, इसका SI मात्रक न्यूटन (N) है।
    """.trimIndent()
}
