/**
 * 公共基础契约包（全局统一响应、业务错误码、异常与项目归属校验接口）。
 *
 * <ul>
 *   <li><b>提供方</b>：{@code block1-infra-ai} 实现 {@link com.teacherai.contract.common.ProjectOwnershipChecker} 与全局异常处理；</li>
 *   <li><b>调用方</b>：全部业务区块（{@code block1 ~ block5}）。</li>
 * </ul>
 */
package com.teacherai.contract.common;
