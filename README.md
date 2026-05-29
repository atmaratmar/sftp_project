# SFTP XML Processor

Spring Boot app that polls an SFTP folder for `.xml` files, validates them, appends a comment, and uploads a `.done` marker back.

## Architecture

```
Ubuntu Server (/home/sftpuser/exchange)
         │
         │  SFTP (password auth)
         ▼
Windows Spring Boot App
    │
    ├── 1. List .xml files
    ├── 2. Download each file
    ├── 3. Validate <name> + <lastname> exist and are non-empty
    │       ├── Valid   → continue processing
    │       └── Invalid → move file to /home/sftpuser/failed/
    ├── 4. Append <!-- Hello World -->
    ├── 5. Rename to .xml.done
    ├── 6. Upload .xml.done back to exchange/
    └── 7. Delete original .xml from exchange/
```

## Project Structure

```
sftp_project/
├── pom.xml                              # Maven config (Spring Boot 3.2.5 + JSch)
└── src/main/
    ├── java/com/example/sftp/
    │   ├── Application.java             # Entry point, @EnableScheduling
    │   ├── service/SftpService.java     # Core SFTP logic
    │   └── scheduler/SftpScheduler.java # Runs every 30s
    └── resources/
        └── application.properties       # SFTP connection config
```

## Files Explained

### `pom.xml`
Maven project using Spring Boot 3.2.5 as parent. Dependencies:
- `spring-boot-starter` — core Spring Boot (auto-config, scheduling, logging)
- `com.github.mwiede:jsch:0.2.21` — maintained JSch fork that supports OpenSSH private key format

### `Application.java`
Standard Spring Boot entry point with `@EnableScheduling` to activate the `@Scheduled` annotation in `SftpScheduler`.

### `application.properties`
Six properties, all injected via `@Value`:
- `sftp.host` / `sftp.port` — server address and port
- `sftp.user` / `sftp.password` — credentials
- `sftp.remoteDir` — folder to poll for `.xml` files
- `sftp.failedDir` — folder where invalid files are moved

### `SftpService.java` (core logic)

**`connectSession()`**
Creates a JSch SSH session using password auth with `StrictHostKeyChecking` disabled (for demo purposes).

**`processXmlFiles()`**
1. **Connect** — opens an SFTP channel to the remote server
2. **List files** — lists the remote directory, filters for `.xml`, sorts by name
3. **Download** — copies each `.xml` to the local temp directory
4. **Validate** — parses the XML with `javax.xml.parsers.DocumentBuilderFactory`, extracts `<name>` and `<lastname>` text content. If either is blank, throws `RuntimeException`
5. **Modify** — appends `<!-- Hello World -->` to the file content
6. **Rename locally** — changes extension from `.xml` to `.xml.done`
7. **Upload** — puts the `.xml.done` file back to the remote `exchange/` folder
8. **Delete original** — removes the `.xml` from `exchange/` so it won't be reprocessed
9. **Error handling** — on any exception (validation failure, network error, etc.), renames the remote file from `exchange/` to `failed/` and cleans up the local temp file

### `SftpScheduler.java`
`@Scheduled(fixedDelay = 30000)` — calls `processXmlFiles()` every 30 seconds. Wraps in try/catch so a failure doesn't stop future runs.

## Setup

### 1. Ubuntu Server (SFTP target)

```bash
# Create directories
sudo mkdir -p /home/sftpuser/exchange /home/sftpuser/failed
sudo chown sftpuser:sftpuser /home/sftpuser/exchange /home/sftpuser/failed
sudo chmod 755 /home/sftpuser/exchange /home/sftpuser/failed
```

### 2. Application Config

Edit `src/main/resources/application.properties`:

```properties
sftp.host=192.168.10.126
sftp.port=22
sftp.user=sftpuser
sftp.password=your_password
sftp.remoteDir=/home/sftpuser/exchange
sftp.failedDir=/home/sftpuser/failed
```

### 3. Build & Run

```bash
mvn spring-boot:run
```

Or build and run the JAR:

```bash
mvn package
java -jar target/sftp-demo-1.0.0.jar
```

## Valid XML Example

Place this in `/home/sftpuser/exchange/`:

```xml
<person>
    <name>John</name>
    <lastname>Doe</lastname>
</person>
```

After processing, `person.xml.done` appears in `exchange/` with `<!-- Hello World -->` appended.

## Invalid XML Example

```xml
<person>
    <name></name>
    <lastname>Doe</lastname>
</person>
```

This will be moved to `/home/sftpuser/failed/test.xml` and left alone.

## Flow Summary

```
exchange/test.xml  ──►  download  ──►  validate
                                          │
                               ┌──────────┴──────────┐
                               ▼                     ▼
                          valid                   invalid
                              │                       │
                    append <!-- HW -->        rename to failed/
                    rename to .done                ✗
                    upload .done back
                    delete original .xml
                              │
                         exchange/test.xml.done  ✅
```
