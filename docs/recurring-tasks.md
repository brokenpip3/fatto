# Recurring tasks

Taskwarrior creates recurring tasks from a series template, each occurrence is a separate task with its own due date, see [how taskwarrior recurrence works](https://taskwarrior.org/docs/recurrence/)

## In Fatto

- create a series with **new task → repeat**, a due date is required
- open **edit series** from a recurring task or **⋮ → recurring series**. Description, project, priority and tag edits apply to future occurrences.
- Use **change schedule** to edit dates or the repeat rule, generated series require replacement, replacing or stopping a series keeps existing tasks.

## Generate tasks on one client

**Fatto does not generate occurrences or handle their expiry**, choose one taskwarrior CLI client to do this.
Enabling generation on several clients can create duplicates, as described in the [Taskwarrior sync manual](https://taskwarrior.org/docs/man/task-sync.5/#avoiding-duplicate-recurring-tasks).

| Client | Setting |
| --- | --- |
| the CLI that generates tasks | `task config recurrence on` |
| every other CLI client | `task config recurrence off` |

On the chosen client run:

```sh
task sync
task all/next
task sync
```

Any report such as `task next` generates the tasks; `task sync` alone does not. Sync Fatto afterward to receive them, completing a task on the phone does not immediately create the next one. This is necessary to avoid duplicates, like mentioned in the taskwarrior sync manual that I linked above.

## Limits

- Supported rules: daily, weekdays, weekly, monthly, yearly, or a positive number of days, weeks, months or years. The until date must be on or after the due date.
- You can keep an imported rule while editing the series’ description, project, priority or tags. To change its schedule, choose a supported rule.
- Fatto preserves recurrence metadata and updates existing status-mask entries when occurrences change status. It reports missing or duplicate occurrences, but does not recreate missing tasks or remove duplicates (again to avoid duplicates, use the CLI to do that)

## Integration tests

The existing `just test-integration` suite includes live Taskwarrior → TSS → Fatto → Taskwarrior round trips for imported `day`, `week`, `month`, and `year` rules. Start the test containers with `just sync-up` first, or use `just test-ci-rust` to manage their lifecycle. Each case uses its own CLI data directory and sync client ID, leaving the seeded tasks untouched. It checks completion, series masks, metadata preservation, and repeated syncs without duplicate tasks.

## Iterative tasks

Taskwarrior 3.6.0 introduced [iterative tasks](https://raw.githubusercontent.com/GothenburgBitFactory/taskwarrior/v3.6.0/doc/man/task-iterative.5.in). Completing the open occurrence creates the next one if the rule has more occurrences. Set an interval, an iteration mode, and at least one of Due, Scheduled, or Wait.

- **Fixed** advances from the current occurrence’s scheduled date.
- **Fixed+** skips missed occurrences.
- **Chained** schedules from the time of completion.

Fatto can sync and complete existing iterative tasks by default. To create, convert, edit, or stop one, turn on **Settings → Taskrc → Enable iterative tasks**. Upgrade all Taskwarrior clients in the same sync group to 3.6.0 or newer first. Taskwarrior 3.5.0 can report errors on ordinary edits after receiving an iterative task.
