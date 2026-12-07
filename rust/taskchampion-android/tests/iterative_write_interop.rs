#[path = "support/recurrence_fixtures.rs"]
#[allow(dead_code)]
mod support;

use serde_json::Value;
use std::collections::BTreeMap;
use std::env;
use std::path::{Path, PathBuf};
use std::process::Command;
use support::{patch, properties, seed, series, wrapper, CHILD0, PARENT};
use taskchampion_android::{
    IterationBaseline, IterationEdit, IterationMode, IterationRule, ReplicaWrapper, StringEdit,
    TaskAddProps, TaskData, TaskStatus,
};
use tempfile::TempDir;
use uuid::Uuid;

const SECRET: &str = "fatto-iterative-write-interop";
const SOURCE: &str = "20000000-0000-4000-8000-000000000001";
const ANCHOR: &str = "2040-01-03T10:00:00Z";
const ANCHOR_SECONDS: &str = "2209197600";

struct SyncGroup {
    url: String,
    client: String,
}

impl SyncGroup {
    fn new() -> Self {
        let url =
            env::var("TASKCHAMPION_SYNC_URL").unwrap_or_else(|_| "http://127.0.0.1:8080".into());
        assert!(
            url.starts_with("http://127.0.0.1:") || url.starts_with("http://localhost:"),
            "use an isolated local TaskChampion sync server"
        );
        Self {
            url,
            client: Uuid::new_v4().to_string(),
        }
    }

    fn sync_app(&self, app: &ReplicaWrapper) {
        app.sync(self.url.clone(), self.client.clone(), SECRET.into())
            .unwrap();
    }
}

fn taskwarrior(variable: &str, expected_version: &str) -> PathBuf {
    let executable = PathBuf::from(env::var_os(variable).expect(variable));
    let version = Command::new(&executable).arg("--version").output().unwrap();
    assert!(version.status.success());
    assert_eq!(
        String::from_utf8_lossy(&version.stdout).trim(),
        expected_version
    );
    executable
}

struct Cli<'a> {
    executable: &'a Path,
    group: &'a SyncGroup,
    data: TempDir,
}

impl<'a> Cli<'a> {
    fn new(executable: &'a Path, group: &'a SyncGroup) -> Self {
        Self {
            executable,
            group,
            data: tempfile::tempdir().unwrap(),
        }
    }

    fn run(&self, args: &[&str]) -> std::process::Output {
        Command::new(self.executable)
            .env("TZ", "UTC")
            .args([
                "rc:/dev/null",
                &format!("rc.data.location:{}", self.data.path().display()),
                &format!("rc.sync.server.url:{}", self.group.url),
                &format!("rc.sync.server.client_id:{}", self.group.client),
                &format!("rc.sync.encryption_secret:{SECRET}"),
                "rc.confirmation:off",
                "rc.hooks:off",
                "rc.recurrence:off",
            ])
            .args(args)
            .output()
            .unwrap()
    }

    fn task(&self, args: &[&str]) -> String {
        let output = self.run(args);
        assert!(
            output.status.success(),
            "task {args:?}: {}\n{}",
            String::from_utf8_lossy(&output.stdout),
            String::from_utf8_lossy(&output.stderr)
        );
        String::from_utf8(output.stdout).unwrap()
    }

    fn ids(&self, description: &str) -> Vec<String> {
        serde_json::from_str::<Vec<Value>>(&self.task(&["export"]))
            .unwrap()
            .into_iter()
            .filter(|task| task["description"] == description)
            .map(|task| task["uuid"].as_str().unwrap().to_owned())
            .collect()
    }

    fn sync(&self) {
        self.task(&["sync"]);
    }
}

fn props(description: &str) -> TaskAddProps {
    TaskAddProps {
        description: description.into(),
        project: Some("home".into()),
        tags: vec!["check".into()],
        due: Some(ANCHOR.into()),
        wait: None,
        scheduled: None,
        start: None,
        priority: None,
        dependencies: vec![],
        date_modes: Default::default(),
    }
}

fn rule() -> IterationRule {
    IterationRule {
        interval: "daily".into(),
        mode: IterationMode::Fixed,
    }
}

fn get(app: &ReplicaWrapper, id: &str) -> TaskData {
    app.get_task(id.into()).unwrap().unwrap()
}

fn edit(app: &ReplicaWrapper, id: &str, action: IterationEdit) {
    let task = get(app, id);
    let lookup = |key| {
        task.udas
            .iter()
            .find(|attribute| attribute.key == key)
            .map(|attribute| attribute.value.clone())
    };
    let baseline = IterationBaseline {
        interval: lookup("iter"),
        mode: lookup("iter_type"),
    };
    let check = |key| StringEdit::Check {
        expected: task
            .native_dates
            .iter()
            .find(|attribute| attribute.key == key)
            .map(|attribute| attribute.value.clone()),
    };
    let mut patch = patch(&task);
    patch.due = check("due");
    patch.scheduled = check("scheduled");
    patch.wait = check("wait");
    app.edit_iteration(patch, baseline, action).unwrap();
}

fn assert_synced_fields(app_path: &Path, cli: &Cli<'_>, id: &str, fields: &[(&str, Option<&str>)]) {
    for replica in [app_path, cli.data.path()] {
        let actual = properties(replica, id);
        for (key, expected) in fields {
            assert_eq!(
                actual.get(*key).map(String::as_str),
                *expected,
                "field {key}"
            );
        }
    }
}

#[test]
#[ignore = "requires TASKWARRIOR_36 and an isolated local TaskChampion sync server"]
fn writes_round_trip_in_both_directions_in_a_mixed_replica() {
    let executable = taskwarrior("TASKWARRIOR_36", "3.6.0");
    let group = SyncGroup::new();
    let cli = Cli::new(&executable, &group);
    let app_dir = tempfile::tempdir().unwrap();
    seed(app_dir.path(), &series("--"));
    let legacy_before = [PARENT, CHILD0].map(|id| properties(app_dir.path(), id));
    let app = wrapper(app_dir.path());
    let ordinary_id = app.add_task(props("Ordinary task")).unwrap().uuid;
    let ordinary_before = properties(app_dir.path(), &ordinary_id);

    // Each replica creates independently before its first sync.
    let app_id = app
        .add_iterative_task(props("From Fatto"), rule())
        .unwrap()
        .uuid;
    cli.task(&[
        "add",
        "From Taskwarrior",
        &format!("due:{ANCHOR}"),
        "iter:daily",
        "iter_type:fixed",
    ]);
    let cli_id = cli.ids("From Taskwarrior").pop().unwrap();
    let app_pending = app.add_task(props("Convert in Taskwarrior")).unwrap().uuid;
    cli.task(&["add", "Convert in Fatto", &format!("wait:{ANCHOR}")]);
    let cli_pending = cli.ids("Convert in Fatto").pop().unwrap();

    cli.sync();
    group.sync_app(&app);
    cli.sync();
    for id in [&app_id, &cli_id] {
        assert_synced_fields(
            app_dir.path(),
            &cli,
            id,
            &[
                ("status", Some("iterative")),
                ("iter", Some("daily")),
                ("iter_type", Some("fixed")),
                ("iter_count", Some("1")),
            ],
        );
    }

    // Convert tasks created by the other client. The wait-only task retains its anchor.
    edit(
        &app,
        &cli_pending,
        IterationEdit::Set {
            interval: Some("daily".into()),
            mode: Some(IterationMode::Fixed),
        },
    );
    cli.task(&[&app_pending, "modify", "iter:daily", "iter_type:fixed"]);
    group.sync_app(&app);
    cli.sync();
    group.sync_app(&app);
    for id in [&app_pending, &cli_pending] {
        assert_synced_fields(
            app_dir.path(),
            &cli,
            id,
            &[("status", Some("iterative")), ("iter_count", Some("1"))],
        );
    }
    assert_synced_fields(
        app_dir.path(),
        &cli,
        &cli_pending,
        &[("due", None), ("wait", Some(ANCHOR_SECONDS))],
    );

    // Both clients update one task before either syncs. Different fields combine
    // on one task, and the later edit to the same field wins on the other.
    edit(
        &app,
        &app_id,
        IterationEdit::Set {
            interval: Some("monthly".into()),
            mode: None,
        },
    );
    edit(
        &app,
        &cli_id,
        IterationEdit::Set {
            interval: Some("weekly".into()),
            mode: None,
        },
    );
    cli.task(&[&app_id, "modify", "iter:weekly"]);
    cli.task(&[&cli_id, "modify", "iter_type:fixed+"]);
    cli.sync();
    group.sync_app(&app);
    cli.sync();
    for id in [&app_id, &cli_id] {
        assert_synced_fields(
            app_dir.path(),
            &cli,
            id,
            &[("iter", Some("weekly")), ("iter_count", Some("1"))],
        );
    }
    assert_synced_fields(
        app_dir.path(),
        &cli,
        &cli_id,
        &[("iter_type", Some("fixed+"))],
    );

    cli.task(&[&app_id, "done"]);
    app.transition_occurrence(cli_id.clone(), TaskStatus::Completed, true)
        .unwrap();
    group.sync_app(&app);
    cli.sync();
    group.sync_app(&app);
    for (name, original) in [("From Fatto", &app_id), ("From Taskwarrior", &cli_id)] {
        let ids = cli.ids(name);
        assert_eq!(ids.len(), 2);
        let successor = ids.iter().find(|id| *id != original).unwrap();
        assert_synced_fields(
            app_dir.path(),
            &cli,
            original,
            &[("status", Some("completed")), ("iter_count", Some("1"))],
        );
        assert_synced_fields(
            app_dir.path(),
            &cli,
            successor,
            &[
                ("status", Some("iterative")),
                ("iter_count", Some("2")),
                ("iter", Some("weekly")),
                ("due", Some("2209802400")),
            ],
        );
    }

    // Stop repeating each task from the client that didn't convert it.
    cli.task(&[&cli_pending, "modify", "iter:"]);
    edit(&app, &app_pending, IterationEdit::Stop);
    cli.sync();
    group.sync_app(&app);
    cli.sync();
    drop(app);
    let reopened = wrapper(app_dir.path());
    for id in [&app_pending, &cli_pending] {
        assert_eq!(get(&reopened, id).status, TaskStatus::Pending);
        assert_synced_fields(
            app_dir.path(),
            &cli,
            id,
            &[
                ("status", Some("pending")),
                ("iter", None),
                ("iter_type", None),
                ("iter_count", None),
            ],
        );
    }
    assert_synced_fields(
        app_dir.path(),
        &cli,
        &cli_pending,
        &[("wait", Some(ANCHOR_SECONDS)), ("due", None)],
    );
    for (id, before) in [PARENT, CHILD0].into_iter().zip(legacy_before) {
        assert_eq!(properties(app_dir.path(), id), before);
        assert_eq!(properties(cli.data.path(), id), before);
    }
    assert_eq!(properties(app_dir.path(), &ordinary_id), ordinary_before);
    assert_eq!(properties(cli.data.path(), &ordinary_id), ordinary_before);
}

#[derive(Clone, Copy, Debug)]
enum ConcurrentWrite {
    Edit,
    Stop,
}

type RawTask = BTreeMap<String, String>;

fn capture_race(path: &Path, ids: &[String]) -> BTreeMap<String, RawTask> {
    ids.iter()
        .map(|id| {
            let raw = properties(path, id);
            let mut observed: RawTask = [
                "status",
                "due",
                "iter",
                "iter_type",
                "iter_count",
                "description",
                "project",
            ]
            .into_iter()
            .filter_map(|field| raw.get(field).map(|value| (field.into(), value.clone())))
            .collect();
            // The clients generate event timestamps locally. Compare their presence and meaning.
            if raw.contains_key("end") {
                observed.insert("end".into(), "present".into());
            }
            (id.clone(), observed)
        })
        .collect()
}

fn run_race(
    executable: &Path,
    write: ConcurrentWrite,
    complete_first: bool,
    completing_syncs_first: bool,
    use_fatto_writer: bool,
) -> BTreeMap<String, RawTask> {
    let group = SyncGroup::new();
    let completing = Cli::new(executable, &group);
    let writing = Cli::new(executable, &group);
    seed(
        completing.data.path(),
        &[(
            SOURCE,
            vec![
                ("description", "Offline race"),
                ("status", "iterative"),
                ("iter", "daily"),
                ("iter_type", "fixed"),
                ("iter_count", "3"),
                ("due", ANCHOR_SECONDS),
            ],
        )],
    );
    let app = use_fatto_writer.then(|| wrapper(writing.data.path()));
    completing.sync();
    let sync_writer = || {
        if let Some(app) = &app {
            group.sync_app(app);
        } else {
            writing.sync();
        }
    };
    sync_writer();

    let complete = || {
        // An unrelated edit to the parent must survive the subsequent rule merge.
        completing.task(&[SOURCE, "modify", "project:offline"]);
        completing.task(&[SOURCE, "done"]);
    };
    let change = || match (write, &app) {
        (ConcurrentWrite::Edit, Some(app)) => edit(
            app,
            SOURCE,
            IterationEdit::Set {
                interval: Some("weekly".into()),
                mode: None,
            },
        ),
        (ConcurrentWrite::Stop, Some(app)) => edit(app, SOURCE, IterationEdit::Stop),
        (ConcurrentWrite::Edit, None) => {
            writing.task(&[SOURCE, "modify", "iter:weekly"]);
        }
        (ConcurrentWrite::Stop, None) => {
            writing.task(&[SOURCE, "modify", "iter:"]);
        }
    };
    if complete_first {
        complete();
        change();
    } else {
        change();
        complete();
    }
    let ids = completing.ids("Offline race");
    assert_eq!(ids.len(), 2, "one completion creates exactly one successor");
    let successor = ids.iter().find(|id| *id != SOURCE).unwrap().to_owned();

    if completing_syncs_first {
        completing.sync();
        sync_writer();
    } else {
        sync_writer();
        completing.sync();
    }
    sync_writer();
    completing.sync();
    assert_eq!(completing.ids("Offline race").len(), 2);
    let writer_ids = if let Some(app) = &app {
        app.all_task_data()
            .unwrap()
            .into_iter()
            .map(|task| task.uuid)
            .collect::<Vec<_>>()
    } else {
        writing.ids("Offline race")
    };
    assert_eq!(writer_ids.len(), 2);
    assert!(writer_ids.contains(&successor));
    let actual = capture_race(completing.data.path(), &ids);
    assert_eq!(capture_race(writing.data.path(), &ids), actual);
    assert_eq!(actual[SOURCE]["project"], "offline");
    assert_eq!(actual[&successor]["iter_count"], "4");
    if matches!(write, ConcurrentWrite::Edit) {
        assert_eq!(
            actual[SOURCE]["status"], "completed",
            "a rule edit cannot reopen the parent"
        );
    }
    actual
}

#[test]
#[ignore = "requires TASKWARRIOR_36 and an isolated local TaskChampion sync server"]
fn offline_rule_edit_and_stop_match_cli_completion_conflicts() {
    let executable = taskwarrior("TASKWARRIOR_36", "3.6.0");
    for write in [ConcurrentWrite::Edit, ConcurrentWrite::Stop] {
        for complete_first in [false, true] {
            for completing_syncs_first in [false, true] {
                let cli = run_race(
                    &executable,
                    write,
                    complete_first,
                    completing_syncs_first,
                    false,
                );
                let fatto = run_race(
                    &executable,
                    write,
                    complete_first,
                    completing_syncs_first,
                    true,
                );
                assert_eq!(
                    fatto, cli,
                    "write={write:?}, complete_first={complete_first}, completing_syncs_first={completing_syncs_first}"
                );
            }
        }
    }
}

#[test]
#[ignore = "requires TASKWARRIOR_35 and an isolated local TaskChampion sync server"]
fn older_taskwarrior_reports_an_error_even_when_an_edit_syncs() {
    let executable = taskwarrior("TASKWARRIOR_35", "3.5.0");
    let group = SyncGroup::new();
    let older = Cli::new(&executable, &group);
    let app_dir = tempfile::tempdir().unwrap();
    let app = wrapper(app_dir.path());
    let ordinary_id = app
        .add_task(props("Ordinary in mixed replica"))
        .unwrap()
        .uuid;
    let id = app
        .add_iterative_task(props("Native iteration"), rule())
        .unwrap()
        .uuid;

    group.sync_app(&app);
    older.sync();
    let output = older.run(&[&ordinary_id, "modify", "project:old-client"]);
    assert!(!output.status.success());
    assert!(String::from_utf8_lossy(&output.stderr).contains("The status 'iterative' is not valid"));
    older.sync();
    group.sync_app(&app);

    assert_eq!(
        get(&app, &ordinary_id).project.as_deref(),
        Some("old-client")
    );
    assert_synced_fields(
        app_dir.path(),
        &older,
        &id,
        &[
            ("status", Some("iterative")),
            ("iter", Some("daily")),
            ("iter_type", Some("fixed")),
            ("iter_count", Some("1")),
            ("due", Some(ANCHOR_SECONDS)),
        ],
    );
}
