package com.smartanime.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smartanime.entity.AppSetting;
import org.apache.ibatis.annotations.Mapper;

/**
 * AppSetting 表的数据访问层。
 *
 * <p>只有主键点查和按主键更新两种用法，继承 BaseMapper 就够了，不需要条件构造器。</p>
 */
@Mapper
public interface AppSettingMapper extends BaseMapper<AppSetting> {
}
