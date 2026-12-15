/**
 * 不可变课时版本快照、块级修订、多格式导出与只读代码块查询契约包。
 *
 * <ul>
 *   <li><b>提供方</b>：{@code block4-lesson-export}（实现 {@link com.teacherai.contract.lesson.LessonVersionService} 与 {@link com.teacherai.contract.lesson.LessonCodeQueryService}）；</li>
 *   <li><b>调用方</b>：{@code block3-orchestration}（候选课时校验与首版提交）、{@code block5-code-sandbox}（只读拉取代码示例）。</li>
 * </ul>
 */
package com.teacherai.contract.lesson;
