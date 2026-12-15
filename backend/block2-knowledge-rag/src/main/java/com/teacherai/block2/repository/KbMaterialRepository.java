package com.teacherai.block2.repository;

import com.teacherai.block2.repository.entity.KbMaterialEntity;
import com.teacherai.contract.knowledge.MaterialStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/** {@code kb_material} 数据访问接口（按 project_id 隔离查询与秒传去重）。 */
public interface KbMaterialRepository extends JpaRepository<KbMaterialEntity, String> {

    List<KbMaterialEntity> findByProjectIdOrderByCreatedAtDesc(String projectId);

    List<KbMaterialEntity> findByProjectIdAndStatus(String projectId, MaterialStatus status);

    Optional<KbMaterialEntity> findFirstByProjectIdAndSha256AndStatusOrderByCreatedAtAsc(
            String projectId, String sha256, MaterialStatus status);
}
