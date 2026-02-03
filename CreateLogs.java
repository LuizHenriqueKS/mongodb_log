import java.io.*;
import java.nio.file.*;
import java.util.Base64;

public class CreateLogs {
    private static final int CHUNK_SIZE = 5 * 1024 * 1024; // 5MB em bytes
    private static final int FILES_PER_FOLDER = 100;
    
    public static void main(String[] args) {
        if (args.length < 1) {
            System.out.println("Uso: java CreateLogs <caminho-do-arquivo>");
            System.exit(1);
        }
        
        String filePath = args[0];
        try {
            convertFileToBase64Chunks(filePath);
        } catch (IOException e) {
            System.err.println("Erro ao processar arquivo: " + e.getMessage());
            e.printStackTrace();
        }
    }
    
    /**
     * Converte um arquivo em base64 e salva em chunks de 5MB
     * @param filePath caminho do arquivo a ser convertido
     * @throws IOException se houver erro ao ler/escrever
     */
    public static void convertFileToBase64Chunks(String filePath) throws IOException {
        File inputFile = new File(filePath);
        
        if (!inputFile.exists()) {
            throw new FileNotFoundException("Arquivo não encontrado: " + filePath);
        }
        
        if (!inputFile.isFile()) {
            throw new IOException("O caminho fornecido não é um arquivo: " + filePath);
        }
        
        // Cria pasta base para armazenar os chunks
        String baseFolderPath = "log" + File.separator + 
                                inputFile.getName().replaceAll("\\.[^.]+$", "") + "_chunks";
        
        System.out.println("Iniciando conversão do arquivo: " + inputFile.getAbsolutePath());
        System.out.println("Pasta de destino: " + baseFolderPath);
        System.out.println("Tamanho do arquivo: " + formatBytes(inputFile.length()));
        System.out.println();
        
        int currentFolderIndex = 1;
        int fileCountInFolder = 0;
        int totalFilesCreated = 0;
        File currentFolder = null;
        FileOutputStream currentOutput = null;
        
        try (FileInputStream fis = new FileInputStream(inputFile);
             Base64OutputStream base64Out = new Base64OutputStream(
                 new ChunkedFileWriter(baseFolderPath))) {
            
            byte[] buffer = new byte[8192]; // Buffer de 8KB para leitura
            int bytesRead;
            long totalBytesRead = 0;
            
            while ((bytesRead = fis.read(buffer)) != -1) {
                base64Out.write(buffer, 0, bytesRead);
                totalBytesRead += bytesRead;
                
                // Mostra progresso a cada 10MB
                if (totalBytesRead % (10 * 1024 * 1024) == 0 || totalBytesRead == inputFile.length()) {
                    System.out.printf("Processado: %s / %s (%.1f%%)%n", 
                        formatBytes(totalBytesRead), 
                        formatBytes(inputFile.length()),
                        (totalBytesRead * 100.0) / inputFile.length());
                }
            }
            
            totalFilesCreated = base64Out.getFileCount();
        }
        
        System.out.println();
        System.out.println("Conversão concluída!");
        System.out.println("Total de arquivos criados: " + totalFilesCreated);
        System.out.println("Pasta de destino: " + baseFolderPath);
    }
    
    /**
     * Formata bytes para formato legível (B, KB, MB, GB)
     */
    private static String formatBytes(long bytes) {
        if (bytes <= 0) return "0 B";
        final String[] units = new String[]{"B", "KB", "MB", "GB", "TB"};
        int digitGroups = (int) (Math.log10(bytes) / Math.log10(1024));
        return String.format("%.2f %s", bytes / Math.pow(1024, digitGroups), units[digitGroups]);
    }
    
    /**
     * Classe customizada que escreve os dados em arquivos de até 5MB
     * e organiza em pastas com até 100 arquivos cada
     */
    static class ChunkedFileWriter extends OutputStream {
        private final String basePath;
        private FileOutputStream currentOutput;
        private int currentFolderIndex = 1;
        private int fileCountInFolder = 0;
        private long bytesInCurrentFile = 0;
        private int totalFiles = 0;
        private File currentFolder;
        
        public ChunkedFileWriter(String basePath) throws IOException {
            this.basePath = basePath;
            createNewFile();
        }
        
        private void createNewFile() throws IOException {
            // Cria nova pasta se necessário
            if (fileCountInFolder == 0) {
                currentFolder = new File(basePath, "folder_" + currentFolderIndex);
                currentFolder.mkdirs();
            }
            
            // Fecha arquivo anterior se existir
            if (currentOutput != null) {
                currentOutput.close();
            }
            
            // Cria novo arquivo
            int fileNumber = fileCountInFolder + 1;
            File newFile = new File(currentFolder, "chunk_" + fileNumber + ".txt");
            currentOutput = new FileOutputStream(newFile);
            bytesInCurrentFile = 0;
            totalFiles++;
        }
        
        @Override
        public void write(int b) throws IOException {
            currentOutput.write(b);
            bytesInCurrentFile++;
            checkAndCreateNewFileIfNeeded();
        }
        
        @Override
        public void write(byte[] b, int off, int len) throws IOException {
            int written = 0;
            while (written < len) {
                int toWrite = (int) Math.min(len - written, CHUNK_SIZE - bytesInCurrentFile);
                currentOutput.write(b, off + written, toWrite);
                bytesInCurrentFile += toWrite;
                written += toWrite;
                
                if (bytesInCurrentFile >= CHUNK_SIZE) {
                    moveToNextFile();
                }
            }
        }
        
        private void checkAndCreateNewFileIfNeeded() throws IOException {
            if (bytesInCurrentFile >= CHUNK_SIZE) {
                moveToNextFile();
            }
        }
        
        private void moveToNextFile() throws IOException {
            fileCountInFolder++;
            
            // Se atingiu 100 arquivos, move para nova pasta
            if (fileCountInFolder >= FILES_PER_FOLDER) {
                currentFolderIndex++;
                fileCountInFolder = 0;
            }
            
            createNewFile();
        }
        
        @Override
        public void close() throws IOException {
            if (currentOutput != null) {
                currentOutput.close();
            }
        }
        
        public int getFileCount() {
            return totalFiles;
        }
    }
    
    /**
     * Classe que envolve um OutputStream e codifica dados em Base64 enquanto escreve
     */
    static class Base64OutputStream extends OutputStream {
        private final OutputStream wrappedStream;
        private final OutputStream base64Encoder;
        private int fileCount = 0;
        
        public Base64OutputStream(OutputStream wrapped) throws IOException {
            this.wrappedStream = wrapped;
            this.base64Encoder = Base64.getEncoder().wrap(wrapped);
        }
        
        @Override
        public void write(int b) throws IOException {
            base64Encoder.write(b);
        }
        
        @Override
        public void write(byte[] b, int off, int len) throws IOException {
            base64Encoder.write(b, off, len);
        }
        
        @Override
        public void close() throws IOException {
            base64Encoder.close();
            wrappedStream.close();
        }
        
        public int getFileCount() {
            if (wrappedStream instanceof ChunkedFileWriter) {
                return ((ChunkedFileWriter) wrappedStream).getFileCount();
            }
            return 0;
        }
    }
}
