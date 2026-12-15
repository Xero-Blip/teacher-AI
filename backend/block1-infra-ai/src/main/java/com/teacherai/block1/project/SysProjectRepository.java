package com.teacherai.block1.project;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * {@code sys_project} 数据访问接口。
 */
public interface SysProjectRepository extends JpaRepository<SysProjectEntity, String> {

    List<SysProjectEntity> findByOwnerIdOrderByUpdatedAtDesc(String ownerId);
}
