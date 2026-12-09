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
| Tool 1 | **JMH** (Java Microbenchmark Harness) – precise benchmarks over several input sizes |
| Tool 2 | **JUnit 5 with own time measurement** (`System.nanoTime`, `assertTimeout`) – simple measurement inside the normal test framework |
| Tool 3 | **VisualVM** – profiler, shows *where* the time is spent (free, runs on all machines) |
| Measuring machine | **All final measurements on one machine** (decide in Phase 0), plugged in, other programs closed – otherwise the numbers of the three tools are not comparable |

---

## 1. Code under test

`ReadingPlanCalculator.createPlan(text, wpm)` turns a text into one `WordTiming` per word (word, ORP index, display time).

**Why this code fits** (draft for chapter 2 of the document):

- The input size is easy to control: the number of words in the text. We can measure 1 000 … 1 000 000 words.
- No database, no network: the runtime depends only on the code, so the tools measure the algorithm and not MySQL.
- We know the code and its tests from LB1 (PIT 39/39), so a change for performance can be checked for correctness right away.

**Expected complexity (theory, to be confirmed by the measurements):**

| Step | Work | Complexity |
|---|---|---|
| `tokenize`: `split("\\s+")` over the whole text | one pass over n characters | O(n) |
| per word: `core()`, `orpIndex`, `delayMs` | constant per word (a word has a bounded length) | O(1) per word |
| `createPlan` | per word once + sum of the times | **O(n)** in total |

So we expect **linear** growth: 10× more words → about 10× more time.

**Suspected weakness (constant factor, not complexity class):** per word the code

- calls `core()` **three times** (in `tokenize`'s filter, in `orpIndex`, in `delayMs`), and every call runs `replaceAll(...)`, which **compiles the regex again** each time;
- calls `word.matches(".*[.!?]")` and `word.matches(".*[,;:]")`, which **also compile a regex** each time.

The tools should show: linear growth (JMH, JUnit), but a high cost per word, and the profiler should point to `Pattern.compile` / `String.replaceAll` / `String.matches` as hot spots (VisualVM). Fixing it (§5) gives a before/after comparison – the assignment counts found weaknesses as a "big advantage".

---

## 2. Phase 0 – Shared foundation (B, ~1.5 h, then A + C review)

Branch `chore/b-lb3-foundation`.

- [ ] 0.1 Decide the measuring machine and note its hardware/software (reuse the table from the LB2 test environment).
- [ ] 0.2 `src/test/java/bbzbl_it_m450/speedreader/complexity/TextGenerator.java`: builds a text with exactly `n` words, **fixed seed** (same text every run), realistic mix: normal words, long words (> 8 letters), words with `.` `,` `!`, numbers, leading punctuation like `(Hello`. One method: `static String text(int words)`.
- [ ] 0.3 Agree on the input sizes: **1 000, 10 000, 100 000, 1 000 000** words (each step ×10, easy to read the growth). Same sizes in all three tools.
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
- `complexity/BenchmarkRunner.java` with a `main` that starts JMH (`new Runner(options).run()`), result also as JSON (`ResultFormatType.JSON`) for the chart. Run it from IntelliJ.
- Output: average time ± error per size → table + log-log chart (time vs. words). Slope ≈ 1 → linear.

### 3.2 JUnit 5 with own time measurement (B)

- `complexity/CreatePlanTimingTest.java` with `@Tag("timing")`.
- `pom.xml`: property `<surefire.excludedGroups>timing</surefire.excludedGroups>` and in the surefire configuration `<excludedGroups>${surefire.excludedGroups}</excludedGroups>`, so the slow test doesn't run in every build. (A value written directly into the plugin configuration could not be overridden from the command line.) Run it on purpose with `.\mvnw.cmd test "-Dgroups=timing" "-Dsurefire.excludedGroups="` or from IntelliJ.
- Per input size: run `createPlan` several times, measure each run with `System.nanoTime()`, report the first run and the median of the rest (shows the JIT warm-up effect that JMH handles for us).
- **Complexity assertion:** `time(10n) / time(n)` must stay clearly below 100 (a quadratic algorithm would give ≈ 100, a linear one ≈ 10). Choose the limit with the measured values, e.g. `< 30`, and explain it.
- `assertTimeout(Duration.ofSeconds(…), …)` for 1 000 000 words as a time budget.
- Output: table per size, ratio between neighbouring sizes, screenshot of the test run.

### 3.3 VisualVM (C)

- Install VisualVM (visualvm.github.io), note the version.
- `complexity/ProfilingHarness.java` with a `main`: generates 1 000 000 words once and calls `createPlan` in a loop for ~60 s, so there is time to attach the profiler.
- VisualVM → attach to the process → **Sampler → CPU** (and **Memory**) → let it run → snapshot.
- Look for the hot spots: we expect `Pattern.compile`, `String.replaceAll`, `String.matches` near the top. Screenshot of the hot-method list and of the call tree down to `ReadingPlanCalculator`.
- Note what VisualVM *cannot* do: it shows where the time goes, but gives no clean "time per input size" – that is the job of JMH/JUnit.

---

## 4. Evaluation criteria and decision matrix (B, decided together)

**At least 5 criteria.** Each one gets: a reason why it matters for us, a weight, and a **scale 1–5 with a definition per value**, so two people give the same score (rubric: "ermöglicht eine objektive Beurteilung"). Draft:

| # | Criterion | Weight | What we measure / score 1 … 5 |
|---|---|---|---|
| K1 | Measurement accuracy / reproducibility | 25 % | Spread of the result over 3 repeated runs at 100 000 words: 5 = < 5 %, 3 = 5–15 %, 1 = > 30 % |
| K2 | Insight into time complexity | 25 % | Can the tool show runtime as a function of n? 5 = several sizes in one run with statistics, 3 = possible by hand, 1 = not possible |
| K3 | Root-cause analysis | 15 % | Does it show *where* the time is spent? 5 = method-level hot spots, 3 = only total time per part, 1 = no |
| K4 | Setup effort | 15 % | Time from zero to the first valid result incl. pom changes: 5 = < 15 min, 3 = 30–60 min, 1 = > 2 h |
| K5 | Integration into build / CI | 10 % | Runs headless with Maven / in GitHub Actions: 5 = yes, without extra work, 3 = with extra config, 1 = only by hand with GUI |
| K6 | Usability / learning curve | 10 % | 5 = usable after reading one page, 3 = needs a tutorial, 1 = needs deep knowledge |

Rules:

- Criteria are fixed **before** the measurements (Phase 0 / first meeting), so the matrix isn't tuned to a favourite.
- Each person scores **all three** tools alone, then the three scores are compared; differences > 1 point are discussed and the reason written down. This makes the matrix traceable (criterion 6).
- Weighted total = Σ (score × weight). The matrix shows scores, weights, totals and a one-line reason per cell.

Licence/cost is **not** a criterion: all three tools are free, so it wouldn't change the result.

---

## 5. Find and fix the weakness (A)

After all three tools have measured the **original** code (baseline):

1. Branch `feature/a-lb3-calculator-patterns`.
2. Precompile the regexes once as `private static final Pattern` constants and use `matcher(...)` instead of `String.replaceAll` / `String.matches`.
3. Compute the core of a word **once** per word in `createPlan` (private helper), keep the public methods `tokenize`, `orpIndex`, `delayMs` and their behaviour unchanged.
4. All LB1 unit tests green, **PIT still 100 %** (threshold is active – watch for equivalent mutants, LB1 plan §7.2).
5. Separate commit, then **all three tools measure again** on the same machine → before/after table per tool.

The fix changes the constant factor, not the complexity class: the curve should stay linear but lower. Write that clearly – it is a good point for the comparison and the reflections.

---

## 6. Work streams

### Estimated workload

| | Person A | Person B | Person C |
|---|---|---|---|
| Setup | review Phase 0 0.5 h | Phase 0 1.5 h | review Phase 0 0.5 h |
| Tool | JMH 4 h | JUnit timing 3 h | VisualVM 3 h |
| Fix + re-measure | fix 2 h, JMH again 0.5 h | JUnit again 0.5 h | VisualVM again 0.5 h |
| Document | ch. Programmcode 1.5 h, JMH chapter 1.5 h | criteria + matrix 3 h, JUnit chapter 1.5 h | ch. Schwerpunkt + Toolauswahl 1.5 h, comparison 2.5 h, VisualVM chapter 1.5 h, structure + PDF 1.5 h |
| Reflection | 1 h | 1 h | 1 h |
| Reviews | review C's PR 0.5 h | review A's PR 0.5 h | review B's PR 0.5 h |
| Presentation | slides + rehearsal 1.5 h | slides + rehearsal 1.5 h | slides + rehearsal 1.5 h |
| **Total** | **≈ 13 h** | **≈ 13 h** | **≈ 14 h** |

### 6.1 Person A – JMH, code under test, fix

**Owned files:** `complexity/CreatePlanBenchmark.java`, `complexity/BenchmarkRunner.java`, JMH part of `pom.xml`, `service/ReadingPlanCalculator.java` (fix).

- [ ] A1 Branch `feature/a-lb3-jmh`. Set up JMH (§3.1), baseline run for all 4 sizes, save the JSON.
- [ ] A2 Chart time vs. words (log-log), table with ± error.
- [ ] A3 Fix the weakness (§5), separate branch and PR.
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
- [ ] C2 VisualVM after A's fix: do the hot spots disappear?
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
5. Evaluierungskriterien – K1–K6 with reason, weight, scale (B)
6. Messumgebung – machine, versions, input sizes, test data (B, from Phase 0)
7. Einsatz der Tools – 7.1 JMH (A), 7.2 JUnit 5 (B), 7.3 VisualVM (C): setup, run, results, screenshots
8. Gefundene Schwachstelle und Optimierung – before/after per tool (A)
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
| C | **Theory vs. practice of time complexity** | Did the measurements confirm O(n)? Why does a "linear" algorithm still have a weakness? What does Big-O not tell you? |

---

## 9. Presentation

The rubric gives 9 of 81 points for it (3 criteria × weight 1). Without it the best possible grade is about 5.4.

- **When:** before the documentation is finished, **not in the last week** (slides from the teacher), and before the last lesson at the latest. Date: §12.
- **Content:** comparison of the three tools (the alternative – one tool in depth – doesn't fit a team of three).
- **Storyline (draft):** what is time complexity → our code and the expected O(n) → one block per tool: setup, what it showed, its limits → decision matrix and result.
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
- [ ] Weakness, fix and before/after documented.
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
