package com.teacherai.block2.repository;

import com.teacherai.block2.repository.entity.KbChunkEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** {@code kb_chunk} 数据访问接口（切片分页查询、项目向量加载与级联清理）。 */
public interface KbChunkRepository extends JpaRepository<KbChunkEntity, String> {

    List<KbChunkEntity> findByProjectId(String projectId);

    Page<KbChunkEntity> findByMaterialIdOrderByChunkIndexAsc(String materialId, Pageable pageable);

    long countByMaterialId(String materialId);

    long countByProjectId(String projectId);

    @Transactional
    @Modifying
    @Query("delete from KbChunkEntity c where c.materialId = :materialId")
    int deleteAllByMaterialId(@Param("materialId") String materialId);
}
