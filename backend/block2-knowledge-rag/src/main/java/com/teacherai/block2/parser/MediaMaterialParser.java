package com.teacherai.block2.parser;

import com.teacherai.block2.config.ConditionalOnRealKnowledgeRag;
import com.teacherai.contract.model.FrameSummaryDTO;
import com.teacherai.contract.model.ModelAdapterClient;
import com.teacherai.contract.model.TranscriptResultDTO;
import com.teacherai.contract.model.TranscriptSegmentDTO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** 音视频解析器：通过区块 1 ModelAdapterClient 完成 ASR 转写与视频关键帧理解，锚点为时间段。 */
@Component
@ConditionalOnRealKnowledgeRag
public class MediaMaterialParser implements MaterialParser {

    private static final Logger log = LoggerFactory.getLogger(MediaMaterialParser.class);

    /** 纯音频：只能做 ASR 转写，绝对不能调用视觉关键帧理解。 */
    private static final Set<String> AUDIO_EXTENSIONS = Set.of(
            "mp3", "wav", "m4a", "aac", "flac", "ogg", "amr"
    );

    /** 视频：先 ASR 转写，再做关键帧多模态理解。 */
    private static final Set<String> VIDEO_EXTENSIONS = Set.of(
            "mp4", "mov", "avi", "mkv", "webm", "flv"
    );

    private static final Set<String> EXTENSIONS = java.util.stream.Stream
            .concat(AUDIO_EXTENSIONS.stream(), VIDEO_EXTENSIONS.stream())
            .collect(java.util.stream.Collectors.toUnmodifiableSet());

    private final ModelAdapterClient modelAdapterClient;

    public MediaMaterialParser(ModelAdapterClient modelAdapterClient) {
        this.modelAdapterClient = modelAdapterClient;
    }

    @Override
    public Set<String> supportedExtensions() {
        return EXTENSIONS;
    }

    private static boolean isVideo(String extension) {
        return extension != null && VIDEO_EXTENSIONS.contains(extension.toLowerCase(java.util.Locale.ROOT));
    }

    @Override
    public ParsedDocument parse(Path file, String extension) {
        List<ParsedSegment> segments = new ArrayList<>();
        String path = file.toAbsolutePath().toString();

        try {
            TranscriptResultDTO transcript = modelAdapterClient.transcribeAudio(path);
            if (transcript != null && transcript.segments() != null) {
                for (TranscriptSegmentDTO segment : transcript.segments()) {
                    if (segment == null || segment.text() == null || segment.text().isBlank()) {
                        continue;
                    }
                    String locator = SourceLocator.timeRange(segment.startSec(), segment.endSec());
                    segments.add(new ParsedSegment(TextNormalizer.normalize(segment.text()), locator, null));
                }
            }
        } catch (Exception ex) {
            log.warn("音视频转写失败: {}", ex.getMessage());
            throw new MaterialParseException("音视频转写失败: " + ex.getMessage(), ex);
        }

        // 只有视频才有画面：音频格式一律不做关键帧理解。
        // 否则 Mock 会给音频混进假的“视频板书”切片，真实模型则要把整份音频送去视觉模型后才报错。
        if (isVideo(extension)) {
            appendKeyframeSegments(path, segments);
        } else {
            log.debug("音频资料 {} 跳过关键帧理解（仅做 ASR 转写）", extension);
        }

        if (segments.isEmpty()) {
            throw new MaterialParseException("音视频未获得任何转写或关键帧内容");
        }
        String title = file.getFileName().toString();
        return new ParsedDocument(title, extension, segments);
    }

    /**
     * 关键帧多模态理解（仅视频调用）。
     *
     * <p>失败只降级不整体失败：视觉适配层不可用时，只要有 ASR 转写结果就仍然算解析成功。</p>
     */
    private void appendKeyframeSegments(String path, List<ParsedSegment> segments) {
        try {
            List<FrameSummaryDTO> frames = modelAdapterClient.analyzeKeyframes(path);
            if (frames == null) {
                return;
            }
            for (FrameSummaryDTO frame : frames) {
                if (frame == null) {
                    continue;
                }
                String text = TextNormalizer.normalize(
                        (frame.summary() == null ? "" : frame.summary())
                                + (frame.ocrText() == null || frame.ocrText().isBlank()
                                ? "" : "\n画面文字：" + frame.ocrText()));
                if (text.isEmpty()) {
                    continue;
                }
                String label = frame.timestampLabel() == null ? "关键帧" : frame.timestampLabel();
                segments.add(new ParsedSegment(text, SourceLocator.keyframe(label), "视频关键帧"));
            }
        } catch (Exception ex) {
            log.debug("关键帧理解已跳过（适配层不支持或该视频无可提取画面）: {}", ex.getMessage());
        }
    }
}
