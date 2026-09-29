package com.smartanime.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smartanime.entity.Subscription;
import org.apache.ibatis.annotations.Mapper;

/**
 * Subscription 表的数据访问层。
 *
 * <p>继承 BaseMapper 即可获得单表 CRUD 与条件构造器能力；
 * 复杂聚合（统计数）放到 Service 里用 QueryWrapper 表达，避免这里堆 XML。</p>
 */
@Mapper
public interface SubscriptionMapper extends BaseMapper<Subscription> {
}
