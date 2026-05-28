package com.example.sftp.scheduler;

import com.example.sftp.service.SftpService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class SftpScheduler {

    @Autowired
    private SftpService sftpService;

    @Scheduled(fixedDelay = 30000)
    public void run() {
        try {
            sftpService.processXmlFiles();
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}
