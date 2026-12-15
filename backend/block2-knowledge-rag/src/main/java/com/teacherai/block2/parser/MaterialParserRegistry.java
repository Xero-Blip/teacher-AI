package com.teacherai.block2.parser;

import com.teacherai.block2.config.ConditionalOnRealKnowledgeRag;
import com.teacherai.contract.common.BusinessException;
import com.teacherai.contract.common.ErrorCode;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** 解析器策略注册表：构造期收集全部 MaterialParser 并按扩展名 O(1) 路由。 */
@Component
@ConditionalOnRealKnowledgeRag
public class MaterialParserRegistry {

    private final Map<String, MaterialParser> parsersByExtension;

    public MaterialParserRegistry(List<MaterialParser> parsers) {
        Map<String, MaterialParser> index = new LinkedHashMap<>();
        for (MaterialParser parser : parsers) {
            for (String extension : parser.supportedExtensions()) {
                MaterialParser previous = index.put(extension.toLowerCase(Locale.ROOT), parser);
                if (previous != null) {
                    throw new IllegalStateException("扩展名 ." + extension + " 被多个解析器声明: "
                            + previous.getClass().getName() + " / " + parser.getClass().getName());
                }
            }
        }
        this.parsersByExtension = Map.copyOf(index);
    }

    public Set<String> supportedExtensions() {
        return parsersByExtension.keySet();
    }

    public boolean supports(String extension) {
        return extension != null && parsersByExtension.containsKey(extension.toLowerCase(Locale.ROOT));
    }

    public Optional<MaterialParser> find(String extension) {
        return extension == null ? Optional.empty()
                : Optional.ofNullable(parsersByExtension.get(extension.toLowerCase(Locale.ROOT)));
    }

    public MaterialParser require(String extension) {
        return find(extension).orElseThrow(() -> new BusinessException(
                ErrorCode.UNSUPPORTED_FILE,
                "不支持的文件格式: " + (extension == null ? "(未知)" : "." + extension)
        ));
    }
}
