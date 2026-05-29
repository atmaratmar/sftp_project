package com.example.sftp.service;

import com.jcraft.jsch.ChannelSftp;
import com.jcraft.jsch.JSch;
import com.jcraft.jsch.Session;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.jcraft.jsch.ChannelSftp.LsEntry;
import java.io.File;
import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Document;
import org.xml.sax.InputSource;

@Service
public class SftpService {

    @Value("${sftp.host}")
    private String host;

    @Value("${sftp.port}")
    private int port;

    @Value("${sftp.user}")
    private String user;

    @Value("${sftp.password}")
    private String password;

    @Value("${sftp.remoteDir}")
    private String remoteDir;

    @Value("${sftp.failedDir}")
    private String failedDir;

    private Session connectSession() throws Exception {
        JSch jsch = new JSch();
        Session session = jsch.getSession(user, host, port);
        session.setPassword(password);
        session.setConfig("StrictHostKeyChecking", "no");
        session.connect();
        return session;
    }

    public void processXmlFiles() throws Exception {
        // 1. Connect to the remote SFTP server
        Session session = connectSession();
        ChannelSftp channel = (ChannelSftp) session.openChannel("sftp");
        channel.connect();

        // 2. List all .xml files in the remote directory
        @SuppressWarnings("unchecked")
        List<LsEntry> files = ((List<LsEntry>) channel.ls(remoteDir)).stream()
                .filter(e -> e.getFilename().endsWith(".xml"))
                .sorted(Comparator.comparing(LsEntry::getFilename))
                .toList();

        for (LsEntry entry : files) {
            String filename = entry.getFilename();
            String remotePath = remoteDir + "/" + filename;
            try {

                // 3. Download the .xml file to local temp directory
                String localPath = System.getProperty("java.io.tmpdir") + "/" + filename;
                channel.get(remotePath, localPath);

                // 4. Validate XML has <name> and <lastname> (must be non-empty)
                Path path = Path.of(localPath);
                String xmlContent = Files.readString(path);
                Document doc = DocumentBuilderFactory.newInstance()
                        .newDocumentBuilder()
                        .parse(new InputSource(new StringReader(xmlContent)));
                String name = doc.getElementsByTagName("name").getLength() > 0
                        ? doc.getElementsByTagName("name").item(0).getTextContent() : "";
                String lastname = doc.getElementsByTagName("lastname").getLength() > 0
                        ? doc.getElementsByTagName("lastname").item(0).getTextContent() : "";
                if (name.isBlank() || lastname.isBlank()) {
                    throw new RuntimeException("Validation failed: <name> and <lastname> must be non-empty in " + filename);
                }

                // 5. Append "<!-- Hello World -->" to the downloaded file
                String content = xmlContent + "\n<!-- Hello World -->";
                Files.writeString(path, content);

                // 6. Rename locally from .xml to .done
                String doneFile = filename.replace(".xml", ".xml.done");
                String localDone = System.getProperty("java.io.tmpdir") + "/" + doneFile;
                Files.move(path, Path.of(localDone));

                // 7. Upload the .done file back to the remote server
                channel.put(localDone, remoteDir + "/" + doneFile);

                // 8. Delete the original .xml from the remote server
                //    This ensures we never re-process the same file.
                //    The .done file on the server signals that the original
                //    .xml has been consumed and processed successfully.
                channel.rm(remotePath);

            } catch (Exception e) {
                System.err.println("Error processing " + filename + ": " + e.getMessage());
                try {
                    channel.rename(remotePath, failedDir + "/" + filename);
                    System.err.println("Moved " + filename + " to failed/");
                } catch (Exception renameErr) {
                    System.err.println("Could not move to failed/: " + renameErr.getMessage());
                }
                // Clean up local temp file if it exists
                String localPath = System.getProperty("java.io.tmpdir") + "/" + filename;
                new File(localPath).delete();
            }
        }

        channel.disconnect();
        session.disconnect();
    }
}
