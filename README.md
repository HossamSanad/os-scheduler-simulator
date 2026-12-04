# OS Scheduler and Memory Simulator

A Java simulation of an operating system kernel: a round-robin scheduler, mutexes, system calls and a fixed-size main memory with swapping to disk.
Project for the Operating Systems course at the German University in Cairo, Spring 2022.

A run of the three sample programs with time slice 2, without the per-cycle trace (`--quiet`, see [Run](#run)):

```
P1 asks for a value ("assign a input"):
P1 asks for a value ("assign b input"):
P2 asks for a value ("assign a input"):
P1 prints: 1 2 3 4 5
P2 asks for a value ("assign b input"):
P3 asks for a value ("assign a input"):
P3 prints: hello
All processes finished at time 29.

Summary
  process  program         arrival  finish  turnaround  cycles  waiting  blocks  swaps
  P1       Program_1.txt         0      15          15       9        6       0      0
  P2       Program_2.txt         1      21          20       9       11       1      1
  P3       Program_3.txt         4      29          25      11       14       1      1
  clock cycles: 29 (29 busy, 0 idle)
```

## What it simulates

- **Processes** read from text programs with a small instruction set: `assign`, `print`, `printFromTo`, `writeFile`, `readFile`, `semWait`, `semSignal`
- **Round-robin scheduling** with a configurable time slice and configurable arrival times
- **Mutexes** for three resources (user input, user output, file access), each with its own blocked queue
- **Memory management**: a 40-word memory holding two processes at a time, each with its PCB (id, state, program counter, memory bounds), variables and instructions
- **Swapping**: when memory is full, a process is written to disk and loaded back when scheduled
- A printout of the queues and memory after every clock cycle, with marked events (arrival, block, unblock, swap, finish)
- A summary table at the end: arrival, finish, turnaround, cycles run, waiting time, blocks and swaps per process

## Architecture

![Kernel model: programs, round-robin scheduler, instruction interpreter, mutexes, system calls, MMU, 40-word main memory, disk and the 20-word process block](docs/architecture.drawio.svg)

## Run

Java 17 or newer. No other dependencies.

```bash
javac -d out src/*.java
java -cp out Hello
```

The program asks for the time slice and the arrival time of each of the three programs (`Program_1.txt`, `Program_2.txt`, `Program_3.txt`), then for the input values the programs request.
Run it from the project folder, the program files are read from the working directory.

```
Time slice: how many clock cycles a process runs before the next one gets the processor (1 or more):
Arrival time of Program_1.txt: the clock cycle in which it arrives (0 or later):
Arrival time of Program_2.txt: the clock cycle in which it arrives (0 or later):
Arrival time of Program_3.txt: the clock cycle in which it arrives (0 or later):
```

The time slice and the arrival times can also be given as arguments. The values the programs ask for still come from standard input, so a whole run can be scripted:

```bash
printf '1\n5\nnotes\nhello\nnotes\n' | java -cp out Hello 2 0 1 4
```

This is time slice 2 and arrival times 0, 1 and 4. Program 1 gets `1` and `5`, program 2 writes `hello` to the file `notes`, program 3 reads `notes` and prints it.

The full trace of this run is 382 lines. Two options make it shorter:

| Option | Output |
| --- | --- |
| `--compact` | the per-cycle trace without the 40-word memory dumps (272 lines for the run above) |
| `--quiet` | no trace: only the prompts, what the programs print, errors and the summary table |

```bash
printf '1\n5\nnotes\nhello\nnotes\n' | java -cp out Hello --quiet 2 0 1 4
```

This prints the output shown at the top of this page.

`java -cp out Hello --help` lists the arguments.

At runtime the simulator creates a `disk` file (swapped out processes) and a `files/` folder (files written by the programs). Both are git-ignored.

## Tests

```bash
javac -d out src/*.java test/*.java
java -cp out SchedulerTest
```

`SchedulerTest` runs three scripted scenarios and checks which process ran in every clock cycle, what was printed, the files written and that memory and disk are empty at the end. It also checks the figures of the summary table, the event markers in the trace, the `--quiet` output, a process that is woken up with no instruction left and a deadlock. The expected values were traced by hand. It prints `all checks passed` or the failed checks. Add `-v` to see the simulator output.

## Instruction set

| Instruction | Meaning |
| --- | --- |
| `assign x y` | store a value in variable `x`. `y` is a variable or a literal |
| `assign x input` | ask the user for a value and store it in `x` |
| `assign x readFile y` | read the file named by `y` and store its text in `x` |
| `print x` | print `x` |
| `printFromTo x y` | print the whole numbers from `x` to `y` |
| `writeFile x y` | write `y` to the file named by `x` |
| `readFile x` | read the file named by `x` |
| `semWait r` | acquire mutex `r`, or block until it is free |
| `semSignal r` | release mutex `r` and wake the first process waiting for it |

`r` is `userInput`, `userOutput` or `file`. An operand is the value of the variable with that name if the process has one, otherwise the text itself.

Every instruction takes one clock cycle. `assign x input` and `assign x readFile y` take two: one for the system call and one for the assignment.

## Rules of the simulation

- Clock cycle `t` runs from time `t` to time `t+1`. An arrival or a finish at the end of the cycle is stamped with time `t+1`.
- A process id is given on arrival, so `P1` is the first process to arrive, not always `Program_1.txt`.
- A process that arrives during a cycle enters the ready queue before the process whose time slice ended in that cycle.
- A `semWait` on a taken mutex uses the cycle and blocks the process. `semSignal` hands the mutex to the first blocked process, which continues after its `semWait`.
- A process is swapped out only when a block is needed: a new process arrives or a process on disk is scheduled. The running process is never swapped out. A blocked process is chosen first (the one blocked last), otherwise the last process in the ready queue.
- A process that comes back from disk can land in the other block. Its bounds and program counter are adjusted.
- Swapping costs no clock cycle.
- If the ready queue is empty and all remaining processes are blocked, the run stops and reports a deadlock.
- A program error (missing file, unknown instruction, non-numeric `printFromTo`) prints an `error` line and the process continues with its next instruction.

## Memory layout

Memory is 40 words. Each process gets a block of 20 words, so two processes fit.

| Words (first block) | Words (second block) | Content |
| --- | --- | --- |
| 0 | 20 | process id |
| 1 | 21 | state |
| 2 | 22 | program counter (a memory index) |
| 3 | 23 | lower bound of the block |
| 4 | 24 | upper bound of the block |
| 5 to 16 | 25 to 36 | instructions, at most 12 |
| 17 to 19 | 37 to 39 | variables as `name value`, at most 3 |

## Output

Each clock cycle prints the running process, the instruction, the queues and one line per memory block. Lines that start with `>>` are events: `ARRIVAL`, `BLOCK`, `UNBLOCK`, `SWAP OUT`, `SWAP IN`, `FINISH`, `ERROR`. All 40 words are printed when a process is loaded or swapped. An excerpt from the run above:

```
---------------- cycle 2 (time 2 to 3) ----------------
  running      P2 (Program_2.txt)
  instruction  semWait userInput
  >> BLOCK     P2 waits for userInput, held by P1
  ready queue  [P1]
  blocked      [P2]   waiting for userInput [P2]  userOutput []  file []
  memory  0-19 P1 READY         pc=6  vars={}
  memory 20-39 P2 BLOCKEDINPUT  pc=26 vars={}
  disk         empty
---------------- cycle 3 (time 3 to 4) ----------------
  running      P1 (Program_1.txt)
  instruction  assign a input
  >> ARRIVAL   P3 (Program_3.txt) at time 4
  >> SWAP OUT  P2 moved from memory 20..39 to disk
  ready queue  [P3]
  blocked      [P2]   waiting for userInput [P2]  userOutput []  file []
  memory  0-19 P1 RUNNING       pc=7  vars={a=1}
  memory 20-39 P3 READY         pc=25 vars={}
  disk         P2
  memory dump (all 40 words):
    ...
```

Cycle 8 starts with a swap, so the memory dump follows:

```
---------------- cycle 8 (time 8 to 9) ----------------
  chosen       P2, but it is on disk
  >> SWAP OUT  P3 moved from memory 20..39 to disk
  >> SWAP IN   P2 moved from disk to memory 20..39
  memory dump (all 40 words):
    content       word  first block              | word  second block
    id               0  1                        |   20  2
    state            1  READY                    |   21  RUNNING
    pc               2  9                        |   22  26
    lower bound      3  0                        |   23  20
    upper bound      4  19                       |   24  39
    instruction      5  semWait userInput        |   25  semWait userInput
    instruction      6  assign a input           |   26  assign a input
    instruction      7  assign b input           |   27  assign b input
    instruction      8  semSignal userInput      |   28  semSignal userInput
    instruction      9  semWait userOutput       |   29  semWait file
    instruction     10  printFromTo a b          |   30  writeFile a b
    instruction     11  semSignal userOutput     |   31  semSignal file
    instruction     12  -                        |   32  -
    instruction     13  -                        |   33  -
    instruction     14  -                        |   34  -
    instruction     15  -                        |   35  -
    instruction     16  -                        |   36  -
    variable        17  a 1                      |   37  -
    variable        18  b 5                      |   38  -
    variable        19  -                        |   39  -
  running      P2 (Program_2.txt)
  instruction  input   (first cycle of "assign a input")
  P2 asks for a value ("assign a input"):
  value read   notes
  ready queue  [P1]
  blocked      [P3]   waiting for userInput [P3]  userOutput []  file []
  memory  0-19 P1 READY         pc=9  vars={a=1, b=5}
  memory 20-39 P2 RUNNING       pc=26 vars={}
  disk         P3
```

The run ends with the summary table shown at the top of this page. In the table, finish is the time at the end of the last cycle of the process, turnaround is finish minus arrival, cycles is the number of clock cycles it ran, waiting is turnaround minus cycles (ready, blocked or on disk), blocks counts the `semWait` calls that blocked it and swaps counts how often it was moved to disk.

## Layout

| File | Purpose |
| --- | --- |
| `src/Hello.java` | entry point |
| `src/Scheduler.java` | scheduling loop and instruction interpreter |
| `src/MMU.java` | memory layout and disk swapping |
| `src/Mutexes.java` | the three mutexes |
| `src/SystemCalls.java` | file and console I/O |
| `src/PCB.java`, `src/Process.java`, `src/Program.java`, `src/State.java` | process model |
| `test/SchedulerTest.java` | scripted scenarios |

## History

The simulator was written as coursework in Spring 2022: the classes, the instruction set, the memory layout, the mutexes with their queues and the round-robin loop are from then.
In 2026 it was completed before publishing: disk swapping was rewritten in `MMU`, input goes through one shared reader so piped input works, a deadlock ends the run, and command-line arguments, the per-cycle trace with marked events and a summary table, the `--compact` and `--quiet` options and `SchedulerTest` were added. [CHANGELOG.md](CHANGELOG.md) has the full list.
