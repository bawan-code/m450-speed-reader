# Work Plan – M450 LB3 Tool Evaluation: Time Complexity (Speed Reader Backend)

Three people (**A** = Bawan, **B** = Noam, **C** = Michael) evaluate three tools for automated testing with the focus **time complexity**: how does the runtime of our code grow with the size of the input?

**Product:** a documentation (German) with tool selection, evaluation criteria, executed measurements, decision matrix, comparison and three reflections, sent as PDF, plus a **presentation** (§9, date open).
**Deadline:** at the latest **45 minutes before the end of the last lesson**. Late delivery costs 0.4 grade points per started 24 h.
**File name:** `M450_LB3_<Klasse>_<Name1>_<Name2>_<Name3>.pdf`, e-mail to `a.buytenhuijs@bbzbl-it.ch`, subject `M450 LB3 <Klasse>`, CC the other two.

| # | Criterion (rubric) | Weight | Owner |
|---|---|---|---|
| 1 | Choice of the test focus, clear reasons | 1 | C |
| 2 | Choice of the program code (suitable to evaluate the tools) | 2 | A |
| 3 | Choice of the three tools, clear reasons | 3 | C (each owner writes the paragraph for their tool) |
| 4 | Evaluation criteria: at least 5, each with a reason, clear, relevant, objective | 3 | B |
| 5 | Use of the tools: tests documented so they can be followed | 3 | each owner for their tool |
| 6 | Evaluation: decision matrix filled in a traceable way | 3 | B (scored together) |
| 7 | Comparison of the tools along the criteria, detailed | 3 | C |
| 8 | Documentation clear and well structured | 3 | C |
| 9 | Three reflections with different focus | 3 | one per person (§8) |
| 10 | Presentation: depth and accuracy of the content | 1 | all (§9) |
| 11 | Presentation: clarity, easy to follow | 1 | all (§9) |
| 12 | Presentation technique | 1 | all (§9) |

**Decisions (2026-12-09):**

| Topic | Decision |
|---|---|
| Team | Same three as LB1/LB2 – the teacher lifted the partner-change rule for us |
| Focus | Time complexity |
| Code under test | `ReadingPlanCalculator.createPlan(text, wpm)` from LB1 (§1) |
| Input series | Two: **S1** number of words (realistic text), **S2** length of one word (punctuation run) – S2 shows the quadratic case (§1) |
| Tool 1 | **JMH** (Java Microbenchmark Harness) – precise benchmarks over several input sizes |
| Tool 2 | **JUnit 5 with own time measurement** (`System.nanoTime`, `assertTimeout`) – simple measurement inside the normal test framework |
| Tool 3 | **VisualVM** – profiler, shows *where* the time is spent (free, runs on all machines) |
| Measuring machine | **All final measurements on one machine** (decide in Phase 0), plugged in, other programs closed – otherwise the numbers of the three tools are not comparable |

---

## 1. Code under test

`ReadingPlanCalculator.createPlan(text, wpm)` turns a text into one `WordTiming` per word (word, ORP index, display time).

**Why this code fits** (draft for chapter 2 of the document):

- The input size is easy to control, in two directions: the number of words in the text (1 000 … 1 000 000) and the length of a single word (1 000 … 16 000 characters).
- No database, no network: the runtime depends only on the code, so the tools measure the algorithm and not MySQL.
- We know the code and its tests from LB1 (PIT 39/39), so a change for performance can be checked for correctness right away.

**Expected complexity (theory, to be confirmed by the measurements):**

| Step | Work | Complexity |
|---|---|---|
| `tokenize`: `split("\\s+")` over the whole text | one pass over n characters | O(n) |
| per word: `core()`, `orpIndex`, `delayMs` | constant per word – **only if words are short** | O(1) per word, O(m²) for a word of length m (see below) |
| `createPlan` | per word once + sum of the times | **O(n)** for realistic text |

So for **S1** (number of words, realistic text) we expect **linear** growth: 10× more words → about 10× more time.

There are two weaknesses, of different kinds:

**W1 – high cost per word (constant factor, not complexity class):** per word the code

- calls `core()` **three times** (in `tokenize`'s filter, in `orpIndex`, in `delayMs`), and every call runs `replaceAll(...)`, which **compiles the regex again** each time;
- calls `word.matches(".*[.!?]")` and `word.matches(".*[,;:]")`, which **also compile a regex** each time.

The tools should show: linear growth (JMH, JUnit), but a high cost per word, and the profiler should point to `Pattern.compile` / `String.replaceAll` / `String.matches` as hot spots (VisualVM).

**W2 – quadratic runtime in the length of a word (complexity class):** `core()` trims with the regex `^[^\p{L}\p{N}]+|[^\p{L}\p{N}]+$`. For a word with a long run of punctuation that is *not* at the end, e.g. `a!!!…!!!b`, the second alternative starts at every position of the run, greedily matches to the end of the run, fails at `$` (because `b` follows) and backtracks step by step. That is ≈ m²/2 steps for a run of length m. A first measurement of the regex alone (one run, not yet on the measuring machine, so the numbers are only a first indication) confirms it – from 4 000 on, doubling the length gives about 4× the time (the small sizes are still noisy; JMH will settle that):

| Run length m | Time |
|---|---|
| 2 000 | 26.5 ms |
| 4 000 | 52 ms |
| 8 000 | 201 ms |
| 16 000 | 814 ms |

`createPlan` calls `core()` three times per word, so one such word of 16 000 characters costs about 2.4 s. Realistic texts don't trigger it (dot leaders in a table of contents are ~50 characters), but an uploaded text can: this is the pattern behind **ReDoS** (regular expression denial of service). The realistic `TextGenerator` (S1) can never find it – that is why we need S2.

Fixing both (§5) gives a before/after comparison – the assignment counts found weaknesses as a "big advantage".

---

## 2. Phase 0 – Shared foundation (B, ~1.5 h, then A + C review)

Branch `chore/b-lb3-foundation`.

- [ ] 0.1 Decide the measuring machine and note its hardware/software (reuse the table from the LB2 test environment).
- [ ] 0.2 `src/test/java/bbzbl_it_m450/speedreader/complexity/TextGenerator.java`: builds a text with exactly `n` words, **fixed seed** (same text every run), realistic mix: normal words, long words (> 8 letters), words with `.` `,` `!`, numbers, leading punctuation like `(Hello`. Methods: `static String text(int words)` (S1) and `static String punctuationRun(int length)` = `"a" + "!".repeat(length) + "b"` (S2).
- [ ] 0.3 Agree on the input sizes. **S1:** 1 000, 10 000, 100 000, 1 000 000 words (each step ×10, easy to read the growth). **S2:** 1 000, 2 000, 4 000, 8 000, 16 000 characters (each step ×2 – quadratic shows as ×4; ×10 steps would make the largest size run for minutes). Same sizes in all three tools.
- [ ] 0.4 Make sure none of the new classes is picked up by PIT or the normal build:
  - package `bbzbl_it_m450.speedreader.complexity` (PIT only targets `service.*Test`),
  - JMH classes end in `Benchmark`, JUnit timing classes get `@Tag("timing")` and are excluded by default (§3.2).
- [ ] 0.5 PR → A + C review → merge (merge commit).

---

## 3. The three tools

Each owner documents for their tool (criterion 5 "Einsatz der Tools"): setup steps, the exact command / run configuration, raw results as a table, screenshots, what the tool showed and what it could not show.

### 3.1 JMH (A)

- `pom.xml` (test scope): `org.openjdk.jmh:jmh-core` and `org.openjdk.jmh:jmh-generator-annprocess`, version in a property (check the latest on Maven Central).
- **Important:** the `maven-compiler-plugin` lists `annotationProcessorPaths` (Lombok). Then Maven runs **only** the processors listed there – add `jmh-generator-annprocess` to that list too, otherwise the JMH annotations are ignored and no benchmark is generated.
- `complexity/CreatePlanBenchmark.java`:
  - `@State(Scope.Benchmark)`, `@Param({"1000", "10000", "100000", "1000000"}) int words`
  - `@Setup`: `text = TextGenerator.text(words)`
  - `@Benchmark` returns `calculator.createPlan(text, 300)` (return the result, so the JIT can't remove the call)
  - `@BenchmarkMode(Mode.AverageTime)`, `@OutputTimeUnit(TimeUnit.MILLISECONDS)`, `@Warmup(iterations = 3)`, `@Measurement(iterations = 5)`, `@Fork(2)`
- `complexity/LongWordBenchmark.java`: the same setup for S2, `@Param({"1000", "2000", "4000", "8000", "16000"}) int length`, text = `TextGenerator.punctuationRun(length)`.
- `complexity/BenchmarkRunner.java` with a `main` that starts JMH (`new Runner(options).run()`), result also as JSON (`ResultFormatType.JSON`) for the chart. Run it from IntelliJ.
- Output: average time ± error per size → table + log-log chart (time vs. words). Slope ≈ 1 → linear (expected for S1), slope ≈ 2 → quadratic (expected for S2 before the fix).

### 3.2 JUnit 5 with own time measurement (B)

- `complexity/CreatePlanTimingTest.java` with `@Tag("timing")`.
- `pom.xml`: property `<surefire.excludedGroups>timing</surefire.excludedGroups>` and in the surefire configuration `<excludedGroups>${surefire.excludedGroups}</excludedGroups>`, so the slow test doesn't run in every build. (A value written directly into the plugin configuration could not be overridden from the command line.) Run it on purpose with `.\mvnw.cmd test "-Dgroups=timing" "-Dsurefire.excludedGroups="` or from IntelliJ.
- Per input size: run `createPlan` several times, measure each run with `System.nanoTime()`, report the first run and the median of the rest (shows the JIT warm-up effect that JMH handles for us).
- **Complexity assertion:** `time(10n) / time(n)` must stay clearly below 100 (a quadratic algorithm would give ≈ 100, a linear one ≈ 10). Choose the limit with the measured values, e.g. `< 30`, and explain it.
- `assertTimeout(Duration.ofSeconds(…), …)` for 1 000 000 words as a time budget.
- **S2 assertion:** `time(2m) / time(m)` must stay below e.g. `3` (linear ≈ 2, quadratic ≈ 4). This test is **red on the original code** and green after the fix (§5) – the same red → fix → green history as in LB2.
- Output: table per size, ratio between neighbouring sizes, screenshot of the test run.

### 3.3 VisualVM (C)

- Install VisualVM (visualvm.github.io), note the version.
- `complexity/ProfilingHarness.java` with a `main`: generates 1 000 000 words once and calls `createPlan` in a loop for ~60 s, so there is time to attach the profiler. A second mode (program argument) does the same with one S2 word of 16 000 characters.
- VisualVM → attach to the process → **Sampler → CPU** (and **Memory**) → let it run → snapshot.
- Look for the hot spots: we expect `Pattern.compile`, `String.replaceAll`, `String.matches` near the top. Screenshot of the hot-method list and of the call tree down to `ReadingPlanCalculator`. In the S2 mode the time should sit in the regex engine's matching classes (`java.util.regex.Pattern$…`) under `String.replaceAll` ← `core()`.
- Note what VisualVM *cannot* do: it shows where the time goes, but gives no clean "time per input size" – that is the job of JMH/JUnit.

---

## 4. Evaluation criteria and decision matrix (B, decided together)

**At least 5 criteria.** Each one gets: a reason why it matters for us, a weight, and a **scale 1–5 with a definition per value**, so two people give the same score (rubric: "ermöglicht eine objektive Beurteilung"). Draft:

| # | Criterion | Weight | What we measure / score 1 … 5 |
|---|---|---|---|
| K1 | Measurement accuracy / reproducibility | 20 % | Spread (max − min) / mean of the result over 3 repeated runs at 100 000 words: 5 = < 5 %, 4 = 5–10 %, 3 = 10–20 %, 2 = 20–30 %, 1 = > 30 % or no comparable time |
| K2 | Insight into time complexity | 20 % | Can the tool show runtime as a function of n? 5 = several sizes in one run, with statistics (error / spread), 4 = several sizes in one run, without statistics, 3 = several sizes, but one run per size started by hand, 2 = one size per run and the time read off by hand, 1 = no time per input size |
| K3 | Root-cause analysis | 15 % | Does it show *where* the time is spent? 5 = hot methods incl. JDK internals (e.g. `Pattern`) with call tree, 4 = hot methods without call tree, 3 = time per own method, measured separately, 2 = only the total time of the measured call, 1 = no time information |
| K4 | Setup effort | 10 % | Time from zero to the first valid result incl. pom changes (stopwatch, by the tool owner): 5 = < 15 min, 4 = 15–30 min, 3 = 30–60 min, 2 = 1–2 h, 1 = > 2 h |
| K5 | Integration into build / CI | 10 % | 5 = one Maven command, headless, result as a file (JSON / XML), 4 = headless with Maven, result only in the console, 3 = headless, but needs extra setup (plugin, own runner class), 2 = headless only with a workaround (e.g. a command-line profiler instead of the GUI), 1 = only by hand with a GUI |
| K6 | Usability / learning curve | 10 % | Sources needed for the first valid result: 5 = the official quickstart only, 4 = quickstart + one more source, 3 = a full tutorial, 2 = several sources and trial and error, 1 = needs deep knowledge (e.g. JVM internals) to read the result correctly |
| K7 | Finds the weakness | 15 % | Which of these does the tool show for S2: (a) the quadratic growth in numbers, (b) the cause (regex backtracking in `core()`), (c) the improvement after the fix? 5 = all three, 4 = two incl. (b), 3 = two without (b), 2 = one, 1 = none |

Weights are a **proposal** – decide them together before the first measurement. Every score 1–5 is defined, so two people scoring alone arrive at the same number. K2 and K3 describe what a tool is built for (JMH resp. VisualVM will win them); K7 scores the *result* on our code instead, so the matrix isn't decided by the choice of criteria alone.

Rules:

- Criteria are fixed **before** the measurements (Phase 0 / first meeting), so the matrix isn't tuned to a favourite.
- Each person scores **all three** tools alone, then the three scores are compared; differences > 1 point are discussed and the reason written down. This makes the matrix traceable (criterion 6).
- Weighted total = Σ (score × weight). The matrix shows scores, weights, totals and a one-line reason per cell.

Licence/cost is **not** a criterion: all three tools are free, so it wouldn't change the result.

---

## 5. Find and fix the weakness (A)

After all three tools have measured the **original** code (baseline):

1. Branch `feature/a-lb3-calculator-patterns`.
2. **W1, commit 1:** precompile all three regexes (the one in `core()`, `.*[.!?]`, `.*[,;:]`) once as `private static final Pattern` constants and use `matcher(...)` instead of `String.replaceAll` / `String.matches`. Compute the core of a word **once** per word in `createPlan` (private helper), keep the public methods `tokenize`, `orpIndex`, `delayMs` and their behaviour unchanged.
3. **W2, commit 2:** replace the regex in `core()` with a loop that moves a start index forward and an end index backward while the code point is not a letter or number – O(m) per word. Careful, so the behaviour stays identical:
   - `\p{N}` also matches `½`, `²`, `Ⅻ`; `Character.isLetterOrDigit` does **not** (digits only). Check `Character.getType` for `DECIMAL_DIGIT_NUMBER`, `LETTER_NUMBER`, `OTHER_NUMBER`, plus `Character.isLetter`.
   - Walk by **code point**, not by `char`, like the regex does (emoji and other characters outside the BMP).
   - Add a unit test for each of the two points before changing the code.
4. All LB1 unit tests green, **PIT still 100 %** (threshold is active – watch for equivalent mutants and loop boundary mutants, LB1 plan §7.2).
5. Then **all three tools measure again** on the same machine → before/after table per tool, both series. JMH also measures after commit 1 alone, so the effect of W1 and W2 can be told apart.

Expected: W1 changes the constant factor – S1 stays linear but lower. W2 changes the complexity class – S2 goes from quadratic to linear (×4 per doubling → ×2). Write both clearly – that contrast is the strongest point for the comparison, the reflections and the presentation.

---

## 6. Work streams

### Estimated workload

| | Person A | Person B | Person C |
|---|---|---|---|
| Setup | review Phase 0 0.5 h | Phase 0 1.5 h | review Phase 0 0.5 h |
| Tool | JMH 4.5 h | JUnit timing 3.5 h | VisualVM 3.5 h |
| Fix + re-measure | fix 3 h, JMH again 0.5 h | JUnit again 0.5 h | VisualVM again 0.5 h |
| Document | ch. Programmcode 1.5 h, JMH chapter 1.5 h | criteria + matrix 3 h, JUnit chapter 1.5 h | ch. Schwerpunkt + Toolauswahl 1.5 h, comparison 2.5 h, VisualVM chapter 1.5 h, structure + PDF 1.5 h |
| Reflection | 1 h | 1 h | 1 h |
| Reviews | review C's PR 0.5 h | review A's PR 0.5 h | review B's PR 0.5 h |
| Presentation | slides + rehearsal 1.5 h | slides + rehearsal 1.5 h | slides + rehearsal 1.5 h |
| **Total** | **≈ 14.5 h** | **≈ 13.5 h** | **≈ 14.5 h** |

### 6.1 Person A – JMH, code under test, fix

**Owned files:** `complexity/CreatePlanBenchmark.java`, `complexity/BenchmarkRunner.java`, JMH part of `pom.xml`, `service/ReadingPlanCalculator.java` (fix).

- [ ] A1 Branch `feature/a-lb3-jmh`. Set up JMH (§3.1), baseline run for both series (S1, S2), save the JSON.
- [ ] A2 Charts time vs. input size (log-log) for S1 and S2, table with ± error.
- [ ] A3 Fix W1 and W2 (§5), two commits, separate branch and PR.
- [ ] A4 JMH after the fix, before/after table.
- [ ] A5 Document: chapter "Auswahl des Programmcodes" (§1 as draft), chapter "JMH" (setup, run, results, screenshots), paragraph "why JMH" for the tool selection.
- [ ] A6 Reflection 1 (§8).
- [ ] A7 PRs → C reviews → merge.

### 6.2 Person B – Phase 0, JUnit timing, criteria and matrix

**Owned files:** `complexity/TextGenerator.java`, `complexity/CreatePlanTimingTest.java`, surefire part of `pom.xml`.

- [ ] B1 Phase 0 (§2).
- [ ] B2 Draft the criteria (§4) and agree on them with A and C **before** the first measurement.
- [ ] B3 Branch `feature/b-lb3-junit-timing`. Timing test (§3.2), baseline run, table, screenshot.
- [ ] B4 JUnit timing after A's fix, before/after table.
- [ ] B5 Organise the scoring: all three score all tools alone, then compare and agree; fill the decision matrix with a reason per cell.
- [ ] B6 Document: chapter "Evaluierungskriterien", chapter "Entscheidungsmatrix", chapter "JUnit 5", paragraph "why JUnit" for the tool selection.
- [ ] B7 Reflection 2 (§8).
- [ ] B8 PRs → A reviews → merge.

### 6.3 Person C – VisualVM, comparison, document owner

**Owned files:** `complexity/ProfilingHarness.java`, the document (structure, final PDF).

- [ ] C1 Branch `feature/c-lb3-visualvm`. Harness (§3.3), baseline profile, screenshots of hot spots and call tree.
- [ ] C2 VisualVM after A's fix: do the hot spots disappear (S1 and S2 mode)?
- [ ] C3 Document: chapter "Auswahl des Testschwerpunkts" (why time complexity and not performance/system integration: no REST layer for load tests, system integration overlaps with LB2, the calculator's input size is easy to scale), chapter "Auswahl der Tools" (intro + the three paragraphs from A, B, C), chapter "VisualVM".
- [ ] C4 Chapter "Vergleich der Tools": per criterion, how the three tools differ, with numbers from the measurements – not only the scores.
- [ ] C5 Final pass: structure, numbering, screenshots readable, table of contents, consistent terms.
- [ ] C6 Reflection 3 (§8).
- [ ] C7 Export PDF, send e-mail (header), CC A and B.
- [ ] C8 PR → B reviews → merge.

---

## 7. Document structure (C sets it up)

1. Einleitung (goal, team, software from LB1)
2. Auswahl des Testschwerpunkts – Zeitkomplexität (C)
3. Auswahl des Programmcodes – `ReadingPlanCalculator.createPlan` incl. theoretical complexity (A)
4. Auswahl der Tools – JMH, JUnit 5, VisualVM (C + one paragraph each)
5. Evaluierungskriterien – K1–K7 with reason, weight, scale (B)
6. Messumgebung – machine, versions, input sizes, test data (B, from Phase 0)
7. Einsatz der Tools – 7.1 JMH (A), 7.2 JUnit 5 (B), 7.3 VisualVM (C): setup, run, results, screenshots
8. Gefundene Schwachstellen (W1, W2) und Optimierung – before/after per tool (A)
9. Entscheidungsmatrix (B)
10. Vergleich der Tools (C)
11. Fazit – which tool for which purpose
12. Reflexionen – 12.1 A, 12.2 B, 12.3 C

---

## 8. Reflections – three different focus areas

The rubric wants three **well-founded** reflections with **different** focus. Each person writes one (½–1 page), with concrete examples from our measurements:

| Person | Focus | Questions to answer |
|---|---|---|
| A | **Measuring correctly** | Why are naïve measurements misleading (JIT warm-up, garbage collector, dead-code elimination)? What did JMH do differently? What did the fix show? |
| B | **Tools in the development process** | Which tool would we put into CI, which only use by hand, and why? What did the criteria and the matrix help with, where were they hard to score objectively? |
| C | **Theory vs. practice of time complexity** | Did the measurements confirm O(n) for S1? Why did realistic test data miss the quadratic case, and what made us find it? What does Big-O not tell you (constant factor W1 vs. complexity class W2)? |

---

## 9. Presentation

The rubric gives 9 of 81 points for it (3 criteria × weight 1). Without it the best possible grade is about 5.4.

- **When:** before the documentation is finished, **not in the last week** (slides from the teacher), and before the last lesson at the latest. Date: §12.
- **Content:** comparison of the three tools (the alternative – one tool in depth – doesn't fit a team of three).
- **Storyline (draft):** "linear on paper, quadratic in practice": what is time complexity → our code and the expected O(n) → the long word that breaks it (W2) → one block per tool: setup, what it showed, its limits → the fix, before/after → decision matrix and result.
- **Who:** each person presents their own tool (A: JMH, B: JUnit + criteria and matrix, C: introduction, VisualVM, result).
- **Length:** about 10 minutes, ask the teacher if there is a limit.
- **Rubric:** depth and accuracy (numbers from our measurements, not only claims), clarity (one message per slide, same charts as in the document), technique (rehearsed once together, timed).

---

## 10. Git workflow

- `main` is always green (unit tests, ITs, PIT 100 %).
- Branches: `chore/b-…`, `feature/a-…`, `feature/b-…`, `feature/c-…`. Create them **without** tracking `origin/main`: `git switch -c <branch> --no-track origin/main`.
- Reviews: A → C, B → A, C → B. Merge commits, no squash (keeps the before/after history of the fix).
- Conflict hot spot: `pom.xml` – A adds JMH, B adds the surefire exclusion. Do them in separate PRs and merge `main` before opening the second.
- Benchmarks and timing tests **don't run in CI** (too slow, and shared CI machines give noisy numbers). Measurements happen on the agreed measuring machine.

---

## 11. Final checklist before sending

**Document (rubric)**
- [ ] Focus chosen and clearly justified.
- [ ] Code under test described, including why it suits time-complexity measurement and its theoretical complexity.
- [ ] Each of the three tools has a clear reason why it was chosen.
- [ ] At least 5 criteria, each with reason, weight and scale with definitions.
- [ ] Use of each tool documented step by step: setup, command, raw results, screenshots.
- [ ] Decision matrix filled with scores, weights, totals and a reason per cell.
- [ ] Comparison per criterion with numbers from our measurements.
- [ ] Both weaknesses (W1 constant factor, W2 quadratic), the fix and before/after for S1 and S2 documented.
- [ ] Three reflections with different focus (A, B, C).
- [ ] Mention tools used at work (Helvetia / employers of A and C), if any, and why they are used there.
- [ ] PDF `M450_LB3_<Klasse>_<Name1>_<Name2>_<Name3>.pdf`, sent at the latest 45 min before the end of the last lesson.

**Presentation**
- [ ] Held before the last lesson, not in the last week.

**Code**
- [ ] `.\mvnw.cmd verify` green, PIT still 100 %.
- [ ] Benchmarks and timing tests excluded from the normal build and from PIT.

---

## 12. Open points

- Class name for the file name and the e-mail subject: `<Klasse>` = ?
- Date of the last lesson (deadline): ?
- Presentation date (not in the last week) and time limit: ?
- Which machine is the measuring machine?
