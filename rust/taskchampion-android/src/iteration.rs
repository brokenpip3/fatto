use super::*;
use taskchampion::Status;

const RULE_KEYS: [&str; 3] = ["iter", "iter_type", "iter_count"];

#[derive(uniffi::Enum, Clone, Copy, Debug)]
pub enum IterationMode {
    Fixed,
    FixedPlus,
    Chained,
}

impl IterationMode {
    fn as_str(self) -> &'static str {
        match self {
            Self::Fixed => "fixed",
            Self::FixedPlus => "fixed+",
            Self::Chained => "chained",
        }
    }
}

#[derive(uniffi::Record, Clone, Debug)]
pub struct IterationRule {
    pub interval: String,
    pub mode: IterationMode,
}

#[derive(uniffi::Record, Clone, Debug)]
pub struct IterationBaseline {
    pub interval: Option<String>,
    pub mode: Option<String>,
}

#[derive(uniffi::Enum, Clone, Debug)]
pub enum IterationEdit {
    Set {
        interval: Option<String>,
        mode: Option<IterationMode>,
    },
    Stop,
}

fn set_rule(
    task: &mut Task,
    interval: Option<String>,
    mode: Option<IterationMode>,
    ops: &mut Operations,
) -> Result<()> {
    for (field, value) in [
        ("iter", interval),
        ("iter_type", mode.map(|mode| mode.as_str().into())),
    ] {
        if let Some(value) = value.filter(|value| task.get_value(field) != Some(value)) {
            task.set_value(field, Some(value), ops)?;
        }
    }
    Ok(())
}

pub(super) fn initialize(task: &mut Task, rule: IterationRule, ops: &mut Operations) -> Result<()> {
    set_rule(task, Some(rule.interval), Some(rule.mode), ops)?;
    validate_timestamps(task, &["due", "scheduled", "wait", "entry"])?;
    task.set_status(Status::Iterative, ops)?;
    Ok(())
}

pub(super) fn validate_timestamps(task: &Task, fields: &[&str]) -> Result<()> {
    for &field in fields {
        if task.get_value(field).is_some() && recurrence::timestamp(task, field).is_none() {
            return Err(TaskError::Internal(format!(
                "Invalid {field} date on iterative task"
            )));
        }
    }
    Ok(())
}

fn is_legacy(task: &Task) -> bool {
    [
        "recur", "rtype", "parent", "imask", "mask", "last", "template",
    ]
    .iter()
    .any(|field| task.get_value(*field).is_some())
}

fn is_check_only(patch: &TaskEditPatch) -> bool {
    [
        &patch.description,
        &patch.project,
        &patch.due,
        &patch.wait,
        &patch.scheduled,
        &patch.start,
        &patch.priority,
    ]
    .iter()
    .all(|edit| !matches!(edit, StringEdit::Replace { .. }))
        && matches!(patch.tags, StringSetEdit::Unchanged)
        && matches!(patch.dependencies, StringSetEdit::Unchanged)
        && !patch.date_modes.has_changes()
}

#[uniffi::export]
impl ReplicaWrapper {
    pub fn add_iterative_task(&self, props: TaskAddProps, rule: IterationRule) -> Result<TaskData> {
        self.add_task_with_iteration(props, Some(rule))
    }

    pub fn edit_iteration(
        &self,
        patch: TaskEditPatch,
        baseline: IterationBaseline,
        edit: IterationEdit,
    ) -> Result<()> {
        self.edit_iteration_with_journal(patch, baseline, edit, None, None)
    }

    pub fn edit_iteration_with_journal(
        &self,
        patch: TaskEditPatch,
        baseline: IterationBaseline,
        edit: IterationEdit,
        start_annotation: Option<String>,
        stop_annotation: Option<String>,
    ) -> Result<()> {
        if [&patch.due, &patch.scheduled, &patch.wait]
            .iter()
            .any(|edit| matches!(edit, StringEdit::Unchanged))
        {
            return Err(TaskError::Internal(
                "Iteration edits require checked due, scheduled, and wait dates".into(),
            ));
        }
        let uuid =
            Uuid::parse_str(&patch.uuid).map_err(|_| TaskError::Internal("Invalid UUID".into()))?;
        let mut replica = self.inner.lock().unwrap();
        let mut task = self
            .rt
            .block_on(replica.get_task(uuid))?
            .ok_or_else(|| TaskError::Internal("Task not found".into()))?;
        let status = task.get_status();
        let mut conflicts = Vec::new();
        if TaskStatus::from(status.clone()) != patch.expected_status {
            conflicts.push("status".into());
        }
        for (field, expected) in [("iter", baseline.interval), ("iter_type", baseline.mode)] {
            if task.get_value(field) != expected.as_deref() {
                conflicts.push(field.into());
            }
        }
        if !conflicts.is_empty() {
            return Err(TaskError::EditConflict {
                uuid: patch.uuid,
                fields: conflicts,
            });
        }
        if is_legacy(&task) {
            return Err(TaskError::Internal(
                "Legacy recurring tasks use their existing recurrence editor".into(),
            ));
        }

        // An offline Stop can race with completion and leave a pending source
        // with completion history. Keeping its UUID out of a new series protects
        // its already-generated successor.
        if status == Status::Pending && task.get_value("end").is_some() {
            return Err(TaskError::Internal(
                "This task has completion history and cannot be made iterative".into(),
            ));
        }
        let was_started = recurrence::timestamp(&task, "start").is_some();
        let mut ops = Operations::new();
        match (status, edit) {
            (
                Status::Pending,
                IterationEdit::Set {
                    interval: Some(interval),
                    mode: Some(mode),
                },
            ) if RULE_KEYS
                .iter()
                .all(|field| task.get_value(*field).is_none()) =>
            {
                apply_edit_patch(&mut task, patch, false, &mut ops)?;
                initialize(&mut task, IterationRule { interval, mode }, &mut ops)?;
            }
            (Status::Iterative, IterationEdit::Set { interval, mode }) => {
                apply_edit_patch(&mut task, patch, false, &mut ops)?;
                set_rule(&mut task, interval, mode, &mut ops)?;
                validate_timestamps(&task, &["due", "scheduled", "wait", "entry"])?;
                if task
                    .get_value("iter_count")
                    .is_some_and(|count| !count.parse::<u32>().is_ok_and(|count| count > 0))
                {
                    return Err(TaskError::Internal(
                        "Invalid iteration count. Stop repeating to keep the current task".into(),
                    ));
                }
                // TaskChampion emits a status update even when its value is unchanged.
                // Keep that operation out of the committed batch so it cannot win over completion.
                task.clone()
                    .set_status(Status::Iterative, &mut Operations::new())?;
            }
            (Status::Iterative, IterationEdit::Stop) if is_check_only(&patch) => {
                apply_edit_patch(&mut task, patch, false, &mut ops)?;
                for field in RULE_KEYS {
                    if task.get_value(field).is_some() {
                        task.set_value(field, None, &mut ops)?;
                    }
                }
                task.set_status(Status::Pending, &mut ops)?;
            }
            _ => {
                return Err(TaskError::Internal(
                    "This task cannot use the requested iteration action".into(),
                ));
            }
        }
        append_start_stop_annotation(
            &mut task,
            was_started,
            start_annotation,
            stop_annotation,
            &mut ops,
        )?;
        if !ops.is_empty() {
            self.rt.block_on(replica.commit_operations(ops))?;
        }
        Ok(())
    }
}
