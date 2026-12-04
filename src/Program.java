import java.io.BufferedReader;
import java.io.FileReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

// A program file: one instruction per line.
public class Program {

	String name;
	List<String> instructions = new ArrayList<>();

	public Program(String fileName) throws IOException {
		name = fileName;
		try (BufferedReader br = new BufferedReader(new FileReader(fileName))) {
			String line;
			while ((line = br.readLine()) != null) {
				line = line.trim().replaceAll("\\s+", " ");
				if (!line.isEmpty())
					instructions.add(line);
			}
		}
		if (instructions.isEmpty())
			throw new IOException(fileName + " has no instructions");
		if (instructions.size() > MMU.MAX_INSTRUCTIONS)
			throw new IOException(fileName + " has more than " + MMU.MAX_INSTRUCTIONS + " instructions");
	}
}
