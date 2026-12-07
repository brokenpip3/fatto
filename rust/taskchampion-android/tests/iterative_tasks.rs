#[path = "support/recurrence_fixtures.rs"]
#[allow(dead_code)]
mod support;

use support::{patch, properties, seed, wrapper, CHILD0};
use taskchampion_android::{StringEdit, TaskStatus};

#[test]
fn pending_request_can_stop_an_iterative_timer_without_demoting_the_task() {
    let dir = tempfile::tempdir().unwrap();
    seed(
        dir.path(),
        &[(
            CHILD0,
            vec![
                ("description", "Running iteration"),
                ("status", "iterative"),
                ("iter", "daily"),
                ("iter_type", "fixed"),
                ("due", "1893456000"),
                ("start", "1893452400"),
            ],
        )],
    );
    let replica = wrapper(dir.path());
    replica
        .transition_occurrence_with_journal(
            CHILD0.into(),
            TaskStatus::Pending,
            true,
            Some("Stopped the timer".into()),
        )
        .unwrap();

    let task = properties(dir.path(), CHILD0);
    assert_eq!(task["status"], "iterative");
    assert_eq!(task["iter"], "daily");
    assert!(!task.contains_key("start"));
    assert!(task
        .iter()
        .any(|(key, value)| { key.starts_with("annotation_") && value == "Stopped the timer" }));
}

#[test]
fn synced_iteration_completes_once_and_preserves_a_valid_schedule() {
    let dir = tempfile::tempdir().unwrap();
    seed(
        dir.path(),
        &[(
            CHILD0,
            vec![
                ("description", "Iterative fixture"),
                ("status", "iterative"),
                ("iter", "FREQ=DAILY;COUNT=2"),
                ("iter_type", "fixed"),
                ("iter_count", "1"),
                ("due", "1893456000"),
                ("until", "1893463200"),
            ],
        )],
    );
    let replica = wrapper(dir.path());
    let current = replica.get_task(CHILD0.into()).unwrap().unwrap();
    assert_eq!(current.status, TaskStatus::Iterative);
    assert!(current.recurrence.is_none());
    let mut edit = patch(&current);
    edit.due = StringEdit::Replace {
        expected: current.due,
        value: None,
    };
    assert!(replica.update_task(edit).is_err());
    assert_eq!(properties(dir.path(), CHILD0)["due"], "1893456000");

    for _ in 0..2 {
        replica
            .transition_occurrence(CHILD0.into(), TaskStatus::Completed, true)
            .unwrap();
    }
    let tasks = replica.all_task_data().unwrap();
    assert_eq!(tasks.len(), 2);
    let next = tasks.iter().find(|task| task.uuid != CHILD0).unwrap();
    let next_props = properties(dir.path(), &next.uuid);
    assert_eq!(next_props["status"], "iterative");
    assert_eq!(next_props["iter_count"], "2");
    assert_eq!(next_props["due"], "1893542400");
    assert_eq!(next_props["until"], "1893549600");
    assert!(next.recurrence.is_none());
    assert!(replica
        .get_task(CHILD0.into())
        .unwrap()
        .unwrap()
        .recurrence
        .is_none());
    replica
        .transition_occurrence(next.uuid.clone(), TaskStatus::Deleted, false)
        .unwrap();
    assert_eq!(replica.all_task_data().unwrap().len(), 2);
    for _ in 0..2 {
        replica
            .transition_occurrence(next.uuid.clone(), TaskStatus::Pending, false)
            .unwrap();
    }
    assert_eq!(
        replica.get_task(next.uuid.clone()).unwrap().unwrap().status,
        TaskStatus::Iterative
    );
    assert!(!properties(dir.path(), &next.uuid).contains_key("end"));
    replica
        .transition_occurrence(next.uuid.clone(), TaskStatus::Completed, true)
        .unwrap();
    assert_eq!(replica.all_task_data().unwrap().len(), 2);
    replica
        .transition_occurrence(CHILD0.into(), TaskStatus::Pending, false)
        .unwrap();
    assert_eq!(
        replica.get_task(CHILD0.into()).unwrap().unwrap().status,
        TaskStatus::Pending
    );
    assert!(!properties(dir.path(), CHILD0).contains_key("iter"));
}

#[test]
fn wait_only_iterations_support_all_three_modes() {
    use chrono::{Duration, Local, TimeZone, Utc};

    let anchor = Local.with_ymd_and_hms(2000, 3, 25, 12, 0, 0).unwrap();
    let anchor_seconds = anchor.timestamp().to_string();
    for mode in ["fixed", "fixed+", "chained"] {
        let dir = tempfile::tempdir().unwrap();
        seed(
            dir.path(),
            &[(
                CHILD0,
                vec![
                    ("description", "Wait-only fixture"),
                    ("status", "iterative"),
                    ("iter", "daily"),
                    ("iter_type", mode),
                    ("wait", &anchor_seconds),
                ],
            )],
        );
        let replica = wrapper(dir.path());
        let before = Utc::now();
        replica
            .transition_occurrence(CHILD0.into(), TaskStatus::Completed, true)
            .unwrap();
        let after = Utc::now();
        let next = replica
            .all_task_data()
            .unwrap()
            .into_iter()
            .find(|task| task.status == TaskStatus::Iterative)
            .unwrap();
        assert!(next.due.is_none());
        let next_wait =
            chrono::DateTime::parse_from_rfc3339(next.wait.as_deref().unwrap()).unwrap();
        match mode {
            "fixed" => {
                let expected = Local.with_ymd_and_hms(2000, 3, 26, 12, 0, 0).unwrap();
                assert_eq!(next_wait.timestamp(), expected.timestamp());
            }
            "fixed+" => {
                assert!(next_wait.timestamp() >= before.timestamp());
                assert!(next_wait.timestamp() <= (after + Duration::hours(26)).timestamp());
            }
            "chained" => {
                assert!(next_wait.timestamp() >= (before + Duration::hours(22)).timestamp());
                assert!(next_wait.timestamp() <= (after + Duration::hours(26)).timestamp());
            }
            _ => unreachable!(),
        }
    }
}

#[test]
#[ignore = "requires TASKWARRIOR_36 and a local TaskChampion sync server"]
fn taskwarrior_and_fatto_converge_when_both_complete_an_iteration() {
    use serde_json::Value;
    use std::{env, process::Command};

    let executable = env::var_os("TASKWARRIOR_36").expect("path to Taskwarrior 3.6.0");
    let version = Command::new(&executable).arg("--version").output().unwrap();
    assert!(version.status.success());
    assert_eq!(String::from_utf8_lossy(&version.stdout).trim(), "3.6.0");

    let url = env::var("TASKCHAMPION_SYNC_URL").unwrap_or_else(|_| "http://127.0.0.1:8080".into());
    assert!(url.starts_with("http://127.0.0.1:") || url.starts_with("http://localhost:"));
    let client = uuid::Uuid::new_v4().to_string();
    let secret = "fatto-iterative-roundtrip";
    let cli_dir = tempfile::tempdir().unwrap();
    let app_dir = tempfile::tempdir().unwrap();
    let app = wrapper(app_dir.path());
    let cli = |args: &[&str]| {
        let out = Command::new(&executable)
            .args([
                "rc:/dev/null",
                &format!("rc.data.location:{}", cli_dir.path().display()),
                &format!("rc.sync.server.url:{url}"),
                &format!("rc.sync.server.client_id:{client}"),
                &format!("rc.sync.encryption_secret:{secret}"),
                "rc.confirmation:off",
                "rc.hooks:off",
                "rc.recurrence:off",
            ])
            .args(args)
            .output()
            .unwrap();
        assert!(
            out.status.success(),
            "task {args:?}: {}\n{}",
            String::from_utf8_lossy(&out.stdout),
            String::from_utf8_lossy(&out.stderr)
        );
        String::from_utf8(out.stdout).unwrap()
    };
    let export = |description: &str| {
        serde_json::from_str::<Vec<Value>>(&cli(&["export"]))
            .unwrap()
            .into_iter()
            .filter(|task| task["description"] == description)
            .collect::<Vec<_>>()
    };
    let sync_app = || {
        app.sync(url.clone(), client.clone(), secret.into())
            .unwrap()
    };

    cli(&[
        "add",
        "Round trip",
        "due:2030-01-01",
        "iter:daily",
        "iter_type:fixed",
    ]);
    let original = export("Round trip").pop().unwrap()["uuid"]
        .as_str()
        .unwrap()
        .to_owned();
    cli(&["add", "Legacy recurrence", "due:2030-01-01", "recur:daily"]);
    let legacy_template = export("Legacy recurrence")
        .into_iter()
        .find(|task| task["status"] == "recurring")
        .unwrap();
    cli(&["sync"]);
    sync_app();
    assert_eq!(
        app.get_task(original.clone()).unwrap().unwrap().status,
        TaskStatus::Iterative
    );

    app.transition_occurrence(original.clone(), TaskStatus::Completed, true)
        .unwrap();
    sync_app();
    cli(&["sync"]);
    let after_app = export("Round trip");
    assert_eq!(after_app.len(), 2);
    assert!(after_app
        .iter()
        .any(|task| task["uuid"] == original && task["status"] == "completed"));
    let next = after_app
        .iter()
        .find(|task| task["status"] == "iterative")
        .unwrap();
    let next_id = next["uuid"].as_str().unwrap();

    cli(&[next_id, "done"]);
    cli(&["sync"]);
    sync_app();
    let next_on_app = app
        .all_task_data()
        .unwrap()
        .into_iter()
        .find(|task| task.status == TaskStatus::Iterative)
        .unwrap();
    let before_conflict = export("Round trip");
    let expected_open = before_conflict
        .iter()
        .find(|task| task["status"] == "iterative")
        .unwrap();
    assert_eq!(expected_open["uuid"], next_on_app.uuid);

    cli(&[&next_on_app.uuid, "done"]);
    app.transition_occurrence(next_on_app.uuid, TaskStatus::Completed, true)
        .unwrap();
    let offline_next = export("Round trip")
        .into_iter()
        .find(|task| task["status"] == "iterative")
        .unwrap();
    sync_app();
    cli(&["sync"]);
    sync_app();
    let merged = export("Round trip");
    let open: Vec<_> = merged
        .iter()
        .filter(|task| task["status"] == "iterative")
        .collect();
    assert_eq!(merged.len(), 4);
    assert_eq!(open.len(), 1);
    assert_eq!(open[0]["uuid"], offline_next["uuid"]);
    assert_eq!(open[0]["due"], offline_next["due"]);
    let legacy_id = legacy_template["uuid"].as_str().unwrap();
    let legacy_after = export("Legacy recurrence")
        .into_iter()
        .find(|task| task["uuid"] == legacy_id)
        .unwrap();
    for field in ["status", "recur", "mask", "due"] {
        assert_eq!(legacy_after[field], legacy_template[field]);
    }
    assert_eq!(
        app.get_task(legacy_id.into()).unwrap().unwrap().status,
        TaskStatus::Recurring
    );
    assert_eq!(
        app.all_task_data()
            .unwrap()
            .iter()
            .filter(|task| task.status == TaskStatus::Iterative)
            .count(),
        1
    );
}

fn iteration_patch(task: &taskchampion_android::TaskData) -> taskchampion_android::TaskEditPatch {
    let check = |field| StringEdit::Check {
        expected: task
            .native_dates
            .iter()
            .find(|pair| pair.key == field)
            .map(|p| p.value.clone()),
    };
    let mut edit = patch(task);
    edit.due = check("due");
    edit.scheduled = check("scheduled");
    edit.wait = check("wait");
    edit
}

#[test]
fn iteration_writes_keep_identity_and_reject_stale_or_invalid_drafts() {
    use support::operation_count;
    use taskchampion_android::{IterationBaseline, IterationEdit, IterationMode};
    let dir = tempfile::tempdir().unwrap();
    seed(
        dir.path(),
        &[(
            CHILD0,
            vec![
                ("description", "Water plants"),
                ("status", "pending"),
                ("wait", "1893456000"),
                ("until", "1893463200"),
                ("custom", "keep"),
            ],
        )],
    );
    let replica = wrapper(dir.path());
    let open = replica.get_task(CHILD0.into()).unwrap().unwrap();
    let empty = IterationBaseline {
        interval: None,
        mode: None,
    };
    let set = |interval: &str| IterationEdit::Set {
        interval: Some(interval.into()),
        mode: Some(IterationMode::Fixed),
    };
    let count = operation_count(dir.path());
    assert!(replica
        .edit_iteration(iteration_patch(&open), empty.clone(), set("nonsense"))
        .is_err());
    assert_eq!(operation_count(dir.path()), count);
    replica
        .edit_iteration(iteration_patch(&open), empty, set("daily"))
        .unwrap();
    let converted = properties(dir.path(), CHILD0);
    assert_eq!(converted["iter_count"], "1");
    assert_eq!(converted["status"], "iterative");
    assert_eq!(converted["custom"], "keep");
    assert_eq!(converted["wait"], "1893456000");
    assert_eq!(converted["until"], "1893463200");

    replica
        .transition_occurrence(CHILD0.into(), TaskStatus::Completed, true)
        .unwrap();
    let next = replica
        .all_task_data()
        .unwrap()
        .into_iter()
        .find(|task| task.status == TaskStatus::Iterative)
        .unwrap();
    let daily = IterationBaseline {
        interval: Some("daily".into()),
        mode: Some("fixed".into()),
    };
    let count = operation_count(dir.path());
    replica
        .edit_iteration(iteration_patch(&next), daily.clone(), set("daily"))
        .unwrap();
    assert_eq!(operation_count(dir.path()), count);
    replica
        .edit_iteration(iteration_patch(&next), daily.clone(), set("weekly"))
        .unwrap();
    assert_eq!(properties(dir.path(), &next.uuid)["iter_count"], "2");
    assert_eq!(
        operation_count(dir.path()) - count,
        2,
        "only iter and modified"
    );
    let count = operation_count(dir.path());
    assert!(replica
        .edit_iteration(iteration_patch(&next), daily, IterationEdit::Stop)
        .is_err());
    assert_eq!(operation_count(dir.path()), count);
    let weekly = IterationBaseline {
        interval: Some("weekly".into()),
        mode: Some("fixed".into()),
    };
    let mut stale_date = iteration_patch(&next);
    stale_date.wait = StringEdit::Check {
        expected: Some("1".into()),
    };
    let mut stale_status = iteration_patch(&next);
    stale_status.expected_status = TaskStatus::Pending;
    for (stale, field) in [(stale_date, "wait"), (stale_status, "status")] {
        assert!(matches!(
            replica.edit_iteration(stale, weekly.clone(), IterationEdit::Stop),
            Err(taskchampion_android::TaskError::EditConflict { fields, .. }) if fields == [field]
        ));
    }
    assert_eq!(operation_count(dir.path()), count);

    let mut start = iteration_patch(&next);
    start.start = StringEdit::Replace {
        expected: None,
        value: Some("2026-01-01T12:00:00Z".into()),
    };
    replica
        .edit_iteration_with_journal(
            start,
            weekly.clone(),
            IterationEdit::Set {
                interval: None,
                mode: None,
            },
            Some("Started while saving the rule".into()),
            None,
        )
        .unwrap();
    let active = replica.get_task(next.uuid.clone()).unwrap().unwrap();
    assert_eq!(
        active.annotations[0].description,
        "Started while saving the rule"
    );
    replica
        .edit_iteration(iteration_patch(&active), weekly, IterationEdit::Stop)
        .unwrap();
    let stopped = properties(dir.path(), &next.uuid);
    assert_eq!(stopped["status"], "pending");
    assert_eq!(stopped["until"], "1893549600");
    assert!(["iter", "iter_type", "iter_count"]
        .iter()
        .all(|key| !stopped.contains_key(*key)));
}

#[test]
fn iterative_creation_is_atomic_and_uses_native_validation() {
    use support::operation_count;
    use taskchampion_android::{IterationMode, IterationRule, TaskAddProps};
    let dir = tempfile::tempdir().unwrap();
    let replica = wrapper(dir.path());
    let props = |wait: Option<&str>| TaskAddProps {
        description: "Water plants".into(),
        project: Some("Home".into()),
        tags: vec!["plants".into()],
        start: None,
        priority: None,
        due: None,
        scheduled: None,
        wait: wait.map(str::to_owned),
        dependencies: Vec::new(),
        date_modes: Default::default(),
    };
    let rule = |interval: &str| IterationRule {
        interval: interval.into(),
        mode: IterationMode::FixedPlus,
    };
    let time = "2030-01-01T00:00:00Z";
    let count = operation_count(dir.path());
    for (prospective, proposed_rule) in [
        (props(None), rule("daily")),
        (props(Some(time)), rule("invalid")),
    ] {
        assert!(replica
            .add_iterative_task(prospective, proposed_rule)
            .is_err());
    }
    assert_eq!(operation_count(dir.path()), count);
    assert!(replica.all_task_data().unwrap().is_empty());
    let created = replica
        .add_iterative_task(props(Some(time)), rule("FREQ=DAILY;COUNT=3"))
        .unwrap();
    let fields = properties(dir.path(), &created.uuid);
    assert_eq!(fields["iter_count"], "1");
    assert_eq!(fields["iter_type"], "fixed+");
    assert_eq!(fields["iter"], "FREQ=DAILY;COUNT=3");
    assert_eq!(fields["wait"], "1893456000");
    assert_eq!(fields["project"], "Home");
    assert!(fields.contains_key("tag_plants"));
}

#[test]
fn iteration_edit_rejects_bad_native_metadata_without_losing_it() {
    use support::{operation_count, series};
    use taskchampion_android::{IterationBaseline, IterationEdit, IterationMode};
    for (field, value) in [
        ("due", "9223372036854775807"),
        ("scheduled", "bad"),
        ("wait", "9223372036854775807"),
        ("entry", "9223372036854775807"),
        ("iter_count", "bad"),
    ] {
        let dir = tempfile::tempdir().unwrap();
        seed(
            dir.path(),
            &[(
                CHILD0,
                vec![
                    ("description", "Imported iteration"),
                    ("status", "iterative"),
                    ("iter", "daily"),
                    ("iter_type", "fixed"),
                    ("scheduled", "1893456000"),
                    (field, value),
                ],
            )],
        );
        let replica = wrapper(dir.path());
        let task = replica.get_task(CHILD0.into()).unwrap().unwrap();
        let baseline = IterationBaseline {
            interval: Some("daily".into()),
            mode: Some("fixed".into()),
        };
        let before = properties(dir.path(), CHILD0);
        let count = operation_count(dir.path());
        let rule_edit = IterationEdit::Set {
            interval: Some("weekly".into()),
            mode: None,
        };
        assert!(
            replica
                .edit_iteration(iteration_patch(&task), baseline.clone(), rule_edit)
                .is_err(),
            "{field}"
        );
        assert_eq!(properties(dir.path(), CHILD0), before);
        assert_eq!(operation_count(dir.path()), count);
        let mut content = patch(&task);
        content.description = StringEdit::Replace {
            expected: Some(task.description.clone()),
            value: Some("New title".into()),
        };
        replica.update_task(content).unwrap();
        assert_eq!(properties(dir.path(), CHILD0)[field], value);
        replica
            .edit_iteration(iteration_patch(&task), baseline, IterationEdit::Stop)
            .unwrap();
        assert_eq!(properties(dir.path(), CHILD0)["status"], "pending");
    }

    let dir = tempfile::tempdir().unwrap();
    seed(dir.path(), &series("--"));
    let replica = wrapper(dir.path());
    let child = replica.get_task(CHILD0.into()).unwrap().unwrap();
    let count = operation_count(dir.path());
    assert!(replica
        .edit_iteration(
            iteration_patch(&child),
            IterationBaseline {
                interval: None,
                mode: None
            },
            IterationEdit::Set {
                interval: Some("daily".into()),
                mode: Some(IterationMode::Fixed)
            },
        )
        .is_err());
    assert_eq!(operation_count(dir.path()), count);
}

#[test]
fn conversion_rejects_pending_source_with_completion_history() {
    use support::operation_count;
    use taskchampion_android::{IterationBaseline, IterationEdit, IterationMode};
    let dir = tempfile::tempdir().unwrap();
    seed(
        dir.path(),
        &[(
            CHILD0,
            vec![
                ("description", "Stopped after concurrent completion"),
                ("status", "pending"),
                ("end", "1893456000"),
                ("due", "1893456000"),
            ],
        )],
    );
    let replica = wrapper(dir.path());
    let source = replica.get_task(CHILD0.into()).unwrap().unwrap();
    let before = properties(dir.path(), CHILD0);
    let count = operation_count(dir.path());
    assert!(replica
        .edit_iteration(
            iteration_patch(&source),
            IterationBaseline {
                interval: None,
                mode: None
            },
            IterationEdit::Set {
                interval: Some("daily".into()),
                mode: Some(IterationMode::Fixed)
            },
        )
        .is_err());
    assert_eq!(operation_count(dir.path()), count);
    assert_eq!(properties(dir.path(), CHILD0), before);
}

#[test]
fn existing_successor_survives_completion_of_a_reopened_source() {
    use support::operation_count;
    let dir = tempfile::tempdir().unwrap();
    let source = [
        ("status", "iterative"),
        ("iter", "daily"),
        ("iter_type", "fixed"),
        ("due", "1893456000"),
    ];
    seed(dir.path(), &[(CHILD0, source.to_vec())]);
    let replica = wrapper(dir.path());
    replica
        .transition_occurrence(CHILD0.into(), TaskStatus::Completed, true)
        .unwrap();
    let next = replica
        .all_task_data()
        .unwrap()
        .into_iter()
        .find(|task| task.status == TaskStatus::Iterative)
        .unwrap();
    seed(
        dir.path(),
        &[
            (CHILD0, source.to_vec()),
            (&next.uuid, vec![("description", "An independent edit")]),
        ],
    );
    let before = properties(dir.path(), &next.uuid);
    let count = operation_count(dir.path());
    let replica = wrapper(dir.path());
    assert!(replica
        .transition_occurrence(CHILD0.into(), TaskStatus::Completed, true)
        .is_err());
    assert_eq!(operation_count(dir.path()), count);
    assert_eq!(properties(dir.path(), &next.uuid), before);
    assert_eq!(properties(dir.path(), CHILD0)["status"], "iterative");
}
