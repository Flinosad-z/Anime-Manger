package com.smartanime.dto;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 守住「确认请求里只有 approve，没有参数」。
 *
 * <p>这条不是洁癖：执行的目标必须来自服务端登记时存下来的那份参数。只要请求体里
 * 出现一个 hash / animeId 之类的字段，将来某次「顺手支持一下直接传参」就会让
 * 用户点着「确认删除《A》」的卡、删掉《B》。</p>
 */
class ConfirmRequestDTOTest {

    @Test
    @DisplayName("确认请求只带 approve 一个字段")
    void onlyApprove() {
        Field[] fields = ConfirmRequest.class.getDeclaredFields();
        assertThat(fields).extracting(Field::getName).containsExactly("approve");
    }
}
