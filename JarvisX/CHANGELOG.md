# Changelog

## 0.4.0 — Downloads and daily challenge
- Fixed: downloading two models at once made one progress bar jump up and down. Each model now has its own progress, and a second tap can no longer write the same file twice.
- Downloads show percent, speed and time left, can be paused and resumed, keep running when you leave the Models screen, and the partial file can be deleted.
- The download dialog warns you on mobile data or a metered network. The free-space check counts other running downloads.
- New: Daily challenge on Home, 8 mixed questions that change each day, with a bonus 10 XP once a day.

## 0.3.0 — Redesign and English learning
**Design**
- A new colour system with Dark, Light and Follow-system themes, saved across restarts. Every text/background pair is tested for WCAG AA contrast, which fixes the dark-on-dark and blue-on-navy text.
- Bottom navigation: Home, Learn, AI Chat, Progress, Profile. All the earlier Jarvis tools are under Profile → Jarvis tools.
- A new Home screen: greeting, level, daily XP ring, streak, next lesson, the AI teacher card, stats, a week chart and 8 quick actions, all from real stored data.

**Learning**
- Placement test and 4 levels (Beginner, Elementary, Intermediate, Advanced), changeable in Profile.
- A 20-lesson path that unlocks at 60 %. It has 9 exercise types with instant feedback, explanations, retry and saved results.
- 14 grammar topics, each with an explanation, a Hindi note, spoken examples and practice.
- Vocabulary: daily words, spaced-repetition flashcards, favourites, search, filters, Hindi meanings, TTS and a quiz.
- Speaking practice that highlights the words that were and weren't recognised. It is labelled as word matching, not a pronunciation score.
- Listening: 12 dialogues and stories with 0.6×–1.2× speed, a transcript after you answer, and key words.
- Writing: 9 tasks. It shows your original, a corrected version, explanations and an optional AI-improved version.
- 12 roleplays with useful phrase chips and an end-of-scene feedback report.
- AI teacher chat: continue a previous session, replay, mute, clear, Hindi toggle, "Now try saying…", and level-adapted prompts.
- Mistake notebook: categories, repeat count, date, review status, delete, and "Practise my mistakes".
- Progress: XP, streak and best streak, a 7-day bar chart, a 30-day calendar, accuracy per skill, weak areas and 12 achievements. Nothing is invented; with no activity everything shows zero.
- Settings: theme, Hindi explanations, an optional daily study reminder (off by default), CSV progress export, and "Delete all learning data".

**Data**
- Room database v2 with a tested 1→2 migration. Encrypted backups now include learning activity.

## 0.2.2
- Fixed the crash after setting the PIN (security check). Added a local crash report shown on the next start.

## 0.2.1
- Safe build: removed notification-listener access (Play Protect block). Focus Mode uses Do Not Disturb.

## 0.2.0
- Safe/Full builds, Focus Mode, to-do, calculator, unit converter, daily briefing, Quick Settings tile and shortcuts.
