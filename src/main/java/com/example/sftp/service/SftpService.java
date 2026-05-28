package com.example.sftp.service;

import com.jcraft.jsch.ChannelSftp;
import com.jcraft.jsch.JSch;
import com.jcraft.jsch.Session;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.jcraft.jsch.ChannelSftp.LsEntry;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;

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
            try {
                String filename = entry.getFilename();
                String remotePath = remoteDir + "/" + filename;

                // 3. Download the .xml file to local temp directory
                String localPath = System.getProperty("java.io.tmpdir") + "/" + filename;
                channel.get(remotePath, localPath);

                // 4. Append "<!-- Hello World -->" to the downloaded file
                Path path = Path.of(localPath);
                String content = Files.readString(path) + "\n<!-- Hello World -->";
                Files.writeString(path, content);

                // 5. Rename locally from .xml to .done
                String doneFile = filename.replace(".xml", ".xml.done");
                String localDone = System.getProperty("java.io.tmpdir") + "/" + doneFile;
                Files.move(path, Path.of(localDone));

                // 6. Upload the .done file back to the remote server
                channel.put(localDone, remoteDir + "/" + doneFile);
                

                // 7. Delete the original .xml from the remote server
                //    This ensures we never re-process the same file.
                //    The .done file on the server signals that the original
                //    .xml has been consumed and processed successfully.
                channel.rm(remotePath);

            } catch (Exception e) {
                e.printStackTrace();
            }
        }

        channel.disconnect();
        session.disconnect();
    }
}
