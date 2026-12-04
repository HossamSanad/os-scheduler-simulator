# Changelog

The simulator is coursework from Spring 2022. This file lists what was added or fixed on top of it.

## 2026-12-04

Readability of the output and one fix.

### Added

- A header line for every clock cycle: `cycle 3 (time 3 to 4)`.
- Event lines marked with `>>`: `ARRIVAL`, `BLOCK`, `UNBLOCK`, `SWAP OUT`, `SWAP IN`, `FINISH`, `ERROR`.
- A summary table at the end of a run: arrival, finish, turnaround, cycles run, waiting time, blocks and swaps per process, and the number of busy and idle clock cycles.
- `--compact`: the trace without the 40-word memory dumps.
- `--quiet` (also `-q`, `--summary`): only the prompts, the program output, errors and the summary table.
- `--help`, and a usage text for wrong arguments.
- Tests for the summary figures, the event markers, the `--quiet` output, a process woken up with nothing left to run and a deadlock.
- Comments on the order of events at the end of a cycle, the choice of the process to swap out, the disk format and the mutex hand-over.

### Changed

- The prompts for the time slice and the arrival times say what the value means and which values are allowed. They name the program file.
- A wrong number is reported with the name of the value, for example `the arrival time of Program_2.txt must be a whole number, 0 or more`.
- A swap that happens before a process runs is printed inside the cycle it belongs to. It was printed under the cycle before.
- Columns of the per-cycle lines and of the memory dump are aligned. The memory dump has a header row.
- Processes are written as `P2` everywhere. Swap lines said `process 2`.
- A deadlock is reported as `Deadlock: stopped at time ...`.

### Fixed

- A process whose last instruction is a blocking `semWait` finishes when it is woken up, without using a clock cycle. This path raised a `NullPointerException`.

## 2026, before publishing

- Swapping was rewritten in `MMU`: a process is written to disk when a block is needed and brought back when it is scheduled.
- Input goes through one shared reader, so piped input works.
- Two programs with the same arrival time are both loaded.
- A process blocked on `userOutput` gets its own blocked state.
- A finished process always frees its memory.
- A deadlock ends the run.
- A value with a space is printed whole.
- The interpreter in `Scheduler` was restructured. Debug output and unused classes were removed.
- The per-cycle output was rewritten.
- The time slice and the arrival times can be given as command-line arguments.
- `SchedulerTest` was added.
