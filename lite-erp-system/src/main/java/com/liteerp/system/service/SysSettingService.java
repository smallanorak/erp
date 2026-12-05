package com.liteerp.system.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.liteerp.system.entity.SysSetting;
import com.liteerp.system.mapper.SysSettingMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 系统参数读写。
 *
 * <p>只做"键值 + 默认值"这一层，不做类型转换；调用方自己 {@code parse}。
 * 这样新增一个参数不需要改这里的代码。</p>
 */
@Service
@RequiredArgsConstructor
public class SysSettingService {

    /** 常用参数键，集中在这里，避免各处拼字符串拼错。 */
    public static final String COMPANY_NAME = "company.name";
    public static final String COMPANY_ADDRESS = "company.address";
    public static final String COMPANY_PHONE = "company.phone";
    public static final String PRINT_FOOTER = "print.footer";
    public static final String DEFAULT_WAREHOUSE_ID = "inventory.defaultWarehouseId";
    public static final String EXPIRY_WARN_DAYS = "inventory.expiryWarnDays";
    /** 经营日报：开关、渠道（auto/wecom/dingtalk/feishu/generic）、webhook 地址。 */
    public static final String DIGEST_ENABLED = "digest.enabled";
    public static final String DIGEST_CHANNEL = "digest.channel";
    public static final String DIGEST_WEBHOOK = "digest.webhook";

    private final SysSettingMapper settingMapper;

    public Map<String, String> all() {
        List<SysSetting> list = settingMapper.selectList(
                new QueryWrapper<SysSetting>().orderByAsc("setting_key"));
        Map<String, String> map = new LinkedHashMap<>();
        for (SysSetting setting : list) {
            map.put(setting.getSettingKey(), setting.getSettingValue());
        }
        return map;
    }

    public String get(String key, String defaultValue) {
        SysSetting setting = settingMapper.selectOne(
                new QueryWrapper<SysSetting>().eq("setting_key", key).last("limit 1"));
        if (setting == null || setting.getSettingValue() == null || setting.getSettingValue().isBlank()) {
            return defaultValue;
        }
        return setting.getSettingValue();
    }

    public int getInt(String key, int defaultValue) {
        String value = get(key, null);
        if (value == null) {
            return defaultValue;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void saveAll(Map<String, String> values) {
        if (values == null || values.isEmpty()) {
            return;
        }
        values.forEach((key, value) -> {
            if (key == null || key.isBlank()) {
                return;
            }
            SysSetting existing = settingMapper.selectOne(
                    new QueryWrapper<SysSetting>().eq("setting_key", key).last("limit 1"));
            if (existing == null) {
                SysSetting setting = new SysSetting();
                setting.setSettingKey(key);
                setting.setSettingValue(value);
                settingMapper.insert(setting);
            } else {
                existing.setSettingValue(value);
                settingMapper.updateById(existing);
            }
        });
    }
}