/**
 * 区块 1 · 备课项目管理与多租户归属校验子域（数据表前缀：{@code sys_project}）。
 *
 * <p>对外向区块 2~5 暴露 {@link com.teacherai.contract.common.ProjectOwnershipChecker} 契约接口，
 * 其余区块在读写任何项目资源前均通过该接口校验「项目存在 + 归属当前教师」，避免跨模块查表。</p>
 */
package com.teacherai.block1.project;
