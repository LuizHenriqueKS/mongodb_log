import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.Base64;

public class ReadLogs {
    
    public static void main(String[] args) {
        if (args.length < 2) {
            System.out.println("Uso: java ReadLogs <pasta-de-chunks> <arquivo-saida>");
            System.exit(1);
        }
        
        String chunksFolder = args[0];
        String outputFile = args[1];
        
        try {
            reconstructFileFromChunks(chunksFolder, outputFile);
        } catch (IOException e) {
            System.err.println("Erro ao reconstruir arquivo: " + e.getMessage());
            e.printStackTrace();
        }
    }
    
    /**
     * Reconstrói o arquivo original a partir dos chunks em base64
     * @param chunksFolder caminho da pasta contendo os chunks
     * @param outputFile caminho do arquivo de saída
     * @throws IOException se houver erro ao ler/escrever
     */
    public static void reconstructFileFromChunks(String chunksFolder, String outputFile) throws IOException {
        File folder = new File(chunksFolder);
        
        if (!folder.exists()) {
            throw new FileNotFoundException("Pasta não encontrada: " + chunksFolder);
        }
        
        if (!folder.isDirectory()) {
            throw new IOException("O caminho fornecido não é uma pasta: " + chunksFolder);
        }
        
        System.out.println("Iniciando reconstrução do arquivo");
        System.out.println("Pasta de origem: " + folder.getAbsolutePath());
        System.out.println("Arquivo de saída: " + outputFile);
        System.out.println();
        
        // Coleta todos os arquivos chunk em ordem
        List<File> chunkFiles = collectChunksInOrder(folder);
        
        if (chunkFiles.isEmpty()) {
            throw new IOException("Nenhum arquivo de chunk encontrado na pasta: " + chunksFolder);
        }
        
        System.out.println("Total de arquivos encontrados: " + chunkFiles.size());
        System.out.println();
        
        long totalBytesWritten = 0;
        long totalChunkSize = 0;
        
        // Calcula tamanho total dos chunks
        for (File chunk : chunkFiles) {
            totalChunkSize += chunk.length();
        }
        
        System.out.println("Tamanho total dos chunks: " + formatBytes(totalChunkSize));
        System.out.println("Iniciando decodificação...");
        System.out.println();
        
        long startTime = System.currentTimeMillis();
        long nextProgressUpdate = 10 * 1024 * 1024; // Próxima atualização a 10MB
        
        try (FileOutputStream fos = new FileOutputStream(outputFile);
             BufferedOutputStream bos = new BufferedOutputStream(fos, 1024 * 1024); // 1MB buffer
             Base64InputStream base64In = new Base64InputStream(
                 new ChunkedFileReader(chunkFiles))) {
            
            byte[] buffer = new byte[512 * 1024]; // Buffer de 512KB para leitura
            int bytesRead;
            
            while ((bytesRead = base64In.read(buffer)) != -1) {
                bos.write(buffer, 0, bytesRead);
                totalBytesWritten += bytesRead;
                
                // Mostra progresso a cada 10MB decodificado
                if (totalBytesWritten >= nextProgressUpdate) {
                    long elapsed = System.currentTimeMillis() - startTime;
                    double speed = (totalBytesWritten / 1024.0 / 1024.0) / (elapsed / 1000.0);
                    System.out.printf("Decodificado: %s (%.2f MB/s)%n", 
                        formatBytes(totalBytesWritten), speed);
                    nextProgressUpdate += 10 * 1024 * 1024;
                }
            }
        }
        
        System.out.println();
        System.out.println("Reconstrução concluída!");
        System.out.println("Bytes escritos: " + formatBytes(totalBytesWritten));
        System.out.println("Arquivo salvo em: " + new File(outputFile).getAbsolutePath());
    }
    
    /**
     * Coleta todos os arquivos de chunk em ordem (folder_1/chunk_1, folder_1/chunk_2, etc)
     */
    private static List<File> collectChunksInOrder(File rootFolder) {
        List<File> chunkFiles = new ArrayList<>();
        
        // Obtém todas as pastas folder_*
        File[] folders = rootFolder.listFiles((dir, name) -> 
            name.matches("folder_\\d+"));
        
        if (folders == null) {
            return chunkFiles;
        }
        
        // Ordena as pastas numericamente
        Arrays.sort(folders, (a, b) -> {
            int numA = Integer.parseInt(a.getName().replace("folder_", ""));
            int numB = Integer.parseInt(b.getName().replace("folder_", ""));
            return Integer.compare(numA, numB);
        });
        
        // Para cada pasta, coleta os chunks em ordem
        for (File folder : folders) {
            File[] chunks = folder.listFiles((dir, name) -> 
                name.matches("chunk_\\d+\\.txt"));
            
            if (chunks != null) {
                // Ordena os chunks numericamente
                Arrays.sort(chunks, (a, b) -> {
                    int numA = Integer.parseInt(a.getName()
                        .replace("chunk_", "").replace(".txt", ""));
                    int numB = Integer.parseInt(b.getName()
                        .replace("chunk_", "").replace(".txt", ""));
                    return Integer.compare(numA, numB);
                });
                
                for (File chunk : chunks) {
                    chunkFiles.add(chunk);
                }
            }
        }
        
        return chunkFiles;
    }
    
    /**
     * Calcula o tamanho aproximado do arquivo decodificado
     */
    private static long getTotalDecodedSize(List<File> chunkFiles) {
        long totalSize = 0;
        for (File f : chunkFiles) {
            totalSize += f.length();
        }
        // Base64 usa 33% mais espaço, então dividimos por 1.33
        return (long) (totalSize / 1.33);
    }
    
    /**
     * Formata bytes para formato legível
     */
    private static String formatBytes(long bytes) {
        if (bytes <= 0) return "0 B";
        final String[] units = new String[]{"B", "KB", "MB", "GB", "TB"};
        int digitGroups = (int) (Math.log10(bytes) / Math.log10(1024));
        return String.format("%.2f %s", bytes / Math.pow(1024, digitGroups), units[digitGroups]);
    }
    
    /**
     * Classe que lê chunks de arquivos em sequência com buffering eficiente
     */
    static class ChunkedFileReader extends InputStream {
        private final List<File> chunkFiles;
        private int currentFileIndex = 0;
        private BufferedInputStream currentInput;
        private boolean closed = false;
        
        public ChunkedFileReader(List<File> chunkFiles) throws IOException {
            this.chunkFiles = chunkFiles;
            openNextFile();
        }
        
        private void openNextFile() throws IOException {
            if (currentInput != null) {
                currentInput.close();
            }
            
            if (currentFileIndex < chunkFiles.size()) {
                currentInput = new BufferedInputStream(
                    new FileInputStream(chunkFiles.get(currentFileIndex)), 
                    512 * 1024); // 512KB buffer por arquivo
                currentFileIndex++;
            }
        }
        
        @Override
        public int read() throws IOException {
            if (closed) {
                return -1;
            }
            
            while (currentInput != null) {
                int b = currentInput.read();
                if (b != -1) {
                    return b;
                }
                openNextFile();
            }
            
            return -1;
        }
        
        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            if (closed) {
                return -1;
            }
            
            while (currentInput != null) {
                int bytesRead = currentInput.read(b, off, len);
                if (bytesRead > 0) {
                    return bytesRead;
                }
                openNextFile();
            }
            
            return -1;
        }
        
        @Override
        public void close() throws IOException {
            if (currentInput != null) {
                currentInput.close();
            }
            closed = true;
        }
    }
    
    /**
     * Classe que decodifica Base64 enquanto lê
     */
    static class Base64InputStream extends InputStream {
        private final InputStream wrappedStream;
        private final InputStream base64Decoder;
        
        public Base64InputStream(InputStream wrapped) {
            this.wrappedStream = wrapped;
            this.base64Decoder = Base64.getDecoder().wrap(wrapped);
        }
        
        @Override
        public int read() throws IOException {
            return base64Decoder.read();
        }
        
        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            return base64Decoder.read(b, off, len);
        }
        
        @Override
        public void close() throws IOException {
            base64Decoder.close();
            wrappedStream.close();
        }
    }
}
