package com.teacherai.contract.chat;

import java.util.List;

/** 发送备课对话消息请求（内容、输入方式与绑定资料 ID）。 */
public record SendMessageRequest(
        String content,
        InputType inputType,
        List<String> boundMaterialIds
) {}
