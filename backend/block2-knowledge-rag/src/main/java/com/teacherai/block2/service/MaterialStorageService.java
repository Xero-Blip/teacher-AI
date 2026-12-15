package com.teacherai.block2.service;

import com.teacherai.block2.config.ConditionalOnRealKnowledgeRag;
import com.teacherai.block2.parser.MaterialParseException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.regex.Pattern;

/** 原件本地存储服务：流式落盘同步计算 SHA-256，并用白名单与路径规范化防路径穿越。 */
@Service
@ConditionalOnRealKnowledgeRag
public class MaterialStorageService {

    private static final Logger log = LoggerFactory.getLogger(MaterialStorageService.class);
    private static final Pattern SAFE_ID = Pattern.compile("^[A-Za-z0-9_-]{1,64}$");

    private final Path storageRoot;

    public MaterialStorageService(@Value("${app.infra.storage-root:../storage}") String storageRoot) {
        this.storageRoot = Paths.get(storageRoot).toAbsolutePath().normalize();
        log.info("Block2 资料存储根目录: {}", this.storageRoot);
    }

    /** 原件落盘结果（含相对路径、SHA-256 与字节大小）。 */
    public record StoredFile(Path absolutePath, String relativePath, String sha256, long sizeBytes) {
    }

    /** 保存上传原件并单遍流式计算 SHA-256。 */
    public StoredFile store(String projectId, String materialId, String extension, MultipartFile file) {
        requireSafeId(projectId, "projectId");
        requireSafeId(materialId, "materialId");
        requireSafeId(extension, "extension");

        Path projectDir = storageRoot.resolve("materials").resolve(projectId);
        Path target = projectDir.resolve(materialId + "." + extension);
        try {
            Files.createDirectories(projectDir);
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (InputStream raw = file.getInputStream();
                 DigestInputStream in = new DigestInputStream(raw, digest)) {
                Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
            }
            String sha256 = HexFormat.of().formatHex(digest.digest());
            String relativePath = "materials/" + projectId + "/" + materialId + "." + extension;
            return new StoredFile(target, relativePath, sha256, Files.size(target));
        } catch (NoSuchAlgorithmException ex) {
            throw new MaterialParseException("JDK 不支持 SHA-256", ex);
        } catch (IOException ex) {
            deleteQuietly(target);
            throw new MaterialParseException("原件落盘失败: " + ex.getMessage(), ex);
        }
    }

    /** 将相对路径解析为绝对路径并校验未越出存储根目录。 */
    public Path resolve(String relativePath) {
        if (relativePath == null || relativePath.isBlank()) {
            throw new MaterialParseException("原件路径为空");
        }
        Path path = storageRoot.resolve(relativePath).normalize();
        if (!path.startsWith(storageRoot)) {
            throw new MaterialParseException("非法的原件路径: " + relativePath);
        }
        return path;
    }

    /** 幂等删除原件并顺手清理空项目目录。 */
    public boolean delete(String relativePath) {
        if (relativePath == null || relativePath.isBlank()) {
            return true;
        }
        try {
            Path path = resolve(relativePath);
            if (Files.deleteIfExists(path)) {
                log.info("已删除原件: {}", path);
            }
            Path parent = path.getParent();
            if (parent != null && Files.isDirectory(parent)) {
                try (var stream = Files.list(parent)) {
                    if (stream.findAny().isEmpty()) {
                        Files.deleteIfExists(parent);
                    }
                }
            }
            return true;
        } catch (IOException ex) {
            log.warn("删除原件失败 {}: {}", relativePath, ex.getMessage());
            return false;
        }
    }

    private void deleteQuietly(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException ignored) {
        }
    }

    private void requireSafeId(String value, String field) {
        if (value == null || !SAFE_ID.matcher(value).matches()) {
            throw new MaterialParseException("非法的 " + field + ": " + value);
        }
    }
}
