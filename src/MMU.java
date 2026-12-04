import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

// Main memory and the disk used for swapping.
//
// Memory is 40 words, split into two blocks of 20. A block holds one process:
//   start+0      process id
//   start+1      state
//   start+2      program counter (a memory index)
//   start+3      lower bound of the block
//   start+4      upper bound of the block
//   start+5..16  instructions (at most 12)
//   start+17..19 variables, stored as "name value" (at most 3)
public class MMU {
	static final int SIZE = 40;
	static final int BLOCK = 20;
	static final int PCB_WORDS = 5;
	static final int MAX_INSTRUCTIONS = 12;
	static final int VAR_OFFSET = PCB_WORDS + MAX_INSTRUCTIONS;
	static final int MAX_VARIABLES = BLOCK - VAR_OFFSET;

	static String[] memory = new String[SIZE];

	// Swapped out processes are kept in this file, 20 lines per process: the
	// words of the block in order, an empty line for an empty word. Line breaks
	// inside a word are escaped (see escape), so one word is always one line.
	static String diskPath = "disk";

	public static void reset() {
		memory = new String[SIZE];
		new File(diskPath).delete();
	}

	// start index of the block that holds the process, or -1
	public static int blockOf(int id) {
		for (int s = 0; s < SIZE; s += BLOCK)
			if (memory[s] != null && Integer.parseInt(memory[s]) == id)
				return s;
		return -1;
	}

	public static boolean inMemory(int id) {
		return blockOf(id) != -1;
	}

	// start index of an empty block, or -1 if both are in use
	public static int freeBlock() {
		for (int s = 0; s < SIZE; s += BLOCK)
			if (memory[s] == null)
				return s;
		return -1;
	}

	// Puts a new process in a free block: PCB, then instructions.
	public static void addToMemory(Program x, PCB pcb) {
		int s = freeBlock();
		if (s == -1)
			throw new IllegalStateException("no free block for process " + pcb.id);
		pcb.start = s;
		pcb.end = s + BLOCK - 1;
		pcb.pcCounter = s + PCB_WORDS;
		for (int i = 0; i < x.instructions.size(); i++)
			memory[s + PCB_WORDS + i] = x.instructions.get(i);
		writePCB(memory, s, pcb);
	}

	// Copies the PCB into memory, or into the disk copy if the process is swapped out.
	public static void writePCB(PCB pcb) {
		int s = blockOf(pcb.id);
		if (s != -1) {
			writePCB(memory, s, pcb);
			return;
		}
		try {
			List<String[]> disk = readDisk();
			for (String[] words : disk)
				if (Integer.parseInt(words[0]) == pcb.id)
					writePCB(words, 0, pcb);
			writeDisk(disk);
		} catch (IOException e) {
			throw new IllegalStateException("cannot update the disk: " + e.getMessage());
		}
	}

	private static void writePCB(String[] words, int s, PCB pcb) {
		words[s] = pcb.id + "";
		words[s + 1] = pcb.state + "";
		words[s + 2] = pcb.pcCounter + "";
		words[s + 3] = pcb.start + "";
		words[s + 4] = pcb.end + "";
	}

	// Removes a finished process from memory.
	public static void free(PCB pcb) {
		int s = blockOf(pcb.id);
		if (s == -1)
			return;
		for (int i = s; i < s + BLOCK; i++)
			memory[i] = null;
	}

	// Moves the process's block from memory to the disk.
	public static void swapOut(PCB pcb) throws IOException {
		int s = blockOf(pcb.id);
		if (s == -1)
			throw new IllegalStateException("process " + pcb.id + " is not in memory");
		String[] words = new String[BLOCK];
		for (int i = 0; i < BLOCK; i++) {
			words[i] = memory[s + i];
			memory[s + i] = null;
		}
		List<String[]> disk = readDisk();
		disk.add(words);
		writeDisk(disk);
		SystemCalls.event("SWAP OUT", "P" + pcb.id + " moved from memory " + s + ".." + (s + BLOCK - 1) + " to disk");
	}

	// Moves the process from the disk to a free block. The block can be a
	// different one than before, so the bounds and the program counter are moved.
	public static void swapIn(PCB pcb) throws IOException {
		int s = freeBlock();
		if (s == -1)
			throw new IllegalStateException("no free block for process " + pcb.id);
		List<String[]> disk = readDisk();
		String[] words = null;
		for (String[] w : disk)
			if (Integer.parseInt(w[0]) == pcb.id)
				words = w;
		if (words == null)
			throw new IllegalStateException("process " + pcb.id + " is not on disk");
		disk.remove(words);
		writeDisk(disk);
		for (int i = 0; i < BLOCK; i++)
			memory[s + i] = words[i];
		// the program counter is a memory index, so it moves by the same distance as the block
		pcb.pcCounter = pcb.pcCounter - pcb.start + s;
		pcb.start = s;
		pcb.end = s + BLOCK - 1;
		writePCB(pcb);
		SystemCalls.event("SWAP IN", "P" + pcb.id + " moved from disk to memory " + s + ".." + (s + BLOCK - 1));
	}

	public static boolean onDisk(int id) {
		try {
			for (String[] w : readDisk())
				if (Integer.parseInt(w[0]) == id)
					return true;
		} catch (IOException e) {
			// no readable disk, so nothing is on it
		}
		return false;
	}

	// ids of the processes on disk
	public static List<Integer> diskIds() {
		List<Integer> ids = new ArrayList<>();
		try {
			for (String[] w : readDisk())
				ids.add(Integer.parseInt(w[0]));
		} catch (IOException e) {
			// same as above
		}
		return ids;
	}

	private static List<String[]> readDisk() throws IOException {
		List<String[]> result = new ArrayList<>();
		File f = new File(diskPath);
		if (!f.isFile())
			return result;
		List<String> lines = Files.readAllLines(f.toPath());
		for (int i = 0; i + BLOCK <= lines.size(); i += BLOCK) {
			String[] words = new String[BLOCK];
			for (int j = 0; j < BLOCK; j++) {
				String line = lines.get(i + j);
				words[j] = line.isEmpty() ? null : unescape(line);
			}
			result.add(words);
		}
		return result;
	}

	private static void writeDisk(List<String[]> disk) throws IOException {
		File f = new File(diskPath);
		if (disk.isEmpty()) {
			f.delete();
			return;
		}
		StringBuilder sb = new StringBuilder();
		for (String[] words : disk)
			for (String w : words)
				sb.append(w == null ? "" : escape(w)).append("\n");
		Files.writeString(f.toPath(), sb.toString());
	}

	// a word can hold the text of a file, which can have line breaks
	private static String escape(String w) {
		return w.replace("\\", "\\\\").replace("\n", "\\n").replace("\r", "\\r");
	}

	private static String unescape(String line) {
		StringBuilder sb = new StringBuilder();
		for (int i = 0; i < line.length(); i++) {
			char c = line.charAt(i);
			if (c == '\\' && i + 1 < line.length()) {
				char d = line.charAt(++i);
				sb.append(d == 'n' ? '\n' : d == 'r' ? '\r' : d);
			} else
				sb.append(c);
		}
		return sb.toString();
	}

	// value of a variable of the process, or null if it has none with that name
	public static String getVariable(PCB pcb, String name) {
		for (int i = pcb.start + VAR_OFFSET; i <= pcb.end; i++) {
			String word = memory[i];
			if (word != null && word.split(" ", 2)[0].equals(name))
				return word.split(" ", 2)[1];
		}
		return null;
	}

	// false if the process already has three other variables
	public static boolean setVariable(PCB pcb, String name, String value) {
		int free = -1;
		for (int i = pcb.start + VAR_OFFSET; i <= pcb.end; i++) {
			String word = memory[i];
			if (word == null) {
				if (free == -1)
					free = i;
			} else if (word.split(" ", 2)[0].equals(name)) {
				memory[i] = name + " " + value;
				return true;
			}
		}
		if (free == -1)
			return false;
		memory[free] = name + " " + value;
		return true;
	}

	// One line for the PCB and one for the variables of each block.
	public static void printSummary() {
		for (int s = 0; s < SIZE; s += BLOCK) {
			String label = String.format("memory %2d-%2d", s, s + BLOCK - 1);
			if (memory[s] == null) {
				SystemCalls.field(label, "free");
				continue;
			}
			StringBuilder vars = new StringBuilder();
			for (int i = s + VAR_OFFSET; i < s + BLOCK; i++) {
				if (memory[i] == null)
					continue;
				String[] parts = memory[i].split(" ", 2);
				if (vars.length() > 0)
					vars.append(", ");
				vars.append(parts[0]).append("=").append(show(parts[1]));
			}
			SystemCalls.field(label, String.format("P%s %-13s pc=%-2s vars={%s}", memory[s], memory[s + 1], memory[s + 2], vars));
		}
		StringBuilder disk = new StringBuilder();
		for (int id : diskIds())
			disk.append(disk.length() > 0 ? ", " : "").append("P").append(id);
		SystemCalls.field("disk", disk.length() == 0 ? "empty" : disk.toString());
	}

	// Every word of memory, two blocks side by side. Printed when the layout
	// changed (a process was loaded or swapped), unless --compact or --quiet is set.
	public static void printMemory() {
		if (!SystemCalls.dumps)
			return;
		String[] labels = { "id", "state", "pc", "lower bound", "upper bound" };
		SystemCalls.trace("  memory dump (all 40 words):");
		SystemCalls.trace(String.format("    %-13s %4s  %-24s | %4s  %-24s", "content", "word", "first block", "word", "second block").stripTrailing());
		for (int i = 0; i < BLOCK; i++) {
			String label = i < PCB_WORDS ? labels[i] : i < VAR_OFFSET ? "instruction" : "variable";
			SystemCalls.trace(String.format("    %-13s %4d  %-24s | %4d  %-24s", label, i, word(i), i + BLOCK, word(i + BLOCK)).stripTrailing());
		}
	}

	private static String word(int i) {
		return memory[i] == null ? "-" : show(memory[i]);
	}

	private static String show(String w) {
		return w.replace("\n", "\\n").replace("\r", "");
	}
}
