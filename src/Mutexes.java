// The three mutexes. Each one stores the id of the process that holds it, or -1.
//
// The owner is stored, not only a taken flag, so that a semSignal from a process
// that does not hold the mutex is refused. The queues of waiting processes are
// kept by the Scheduler: on semSignal it gives the mutex straight to the first
// waiting process, so a third process cannot take it in between.
public class Mutexes {

	private static int fileId = -1;
	private static int inputId = -1;
	private static int outputId = -1;

	public static boolean isResource(String resourceName) {
		return resourceName.equals("file") || resourceName.equals("userInput") || resourceName.equals("userOutput");
	}

	// true if the process now holds the resource
	public static boolean getResource(int processId, String resourceName) {
		if (resourceName.equals("file")) {
			if (fileId == -1) {
				fileId = processId;
				return true;
			}
			return false;
		} else if (resourceName.equals("userInput")) {
			if (inputId == -1) {
				inputId = processId;
				return true;
			}
			return false;
		} else if (resourceName.equals("userOutput")) {
			if (outputId == -1) {
				outputId = processId;
				return true;
			}
			return false;
		}
		return false;
	}

	// true if the process held the resource and it is now free
	public static boolean releaseResource(int processId, String resourceName) {
		if (resourceName.equals("file")) {
			if (fileId == processId) {
				fileId = -1;
				return true;
			}
			return false;
		} else if (resourceName.equals("userInput")) {
			if (inputId == processId) {
				inputId = -1;
				return true;
			}
			return false;
		} else if (resourceName.equals("userOutput")) {
			if (outputId == processId) {
				outputId = -1;
				return true;
			}
			return false;
		}
		return false;
	}

	// id of the holder, or -1
	public static int owner(String resourceName) {
		if (resourceName.equals("file"))
			return fileId;
		if (resourceName.equals("userInput"))
			return inputId;
		if (resourceName.equals("userOutput"))
			return outputId;
		return -1;
	}

	public static void reset() {
		fileId = -1;
		inputId = -1;
		outputId = -1;
	}
}
