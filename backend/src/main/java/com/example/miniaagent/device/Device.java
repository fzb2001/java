package com.example.miniaagent.device;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 设备实体（对应 device 表）
 */
@Data
@TableName("device")
public class Device {

    /** 数据库主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 设备唯一标识（如 CHILLER-001） */
    @TableField("device_id")
    private String deviceId;

    /** 设备名称 */
    @TableField("device_name")
    private String deviceName;

    /** 设备类型（CHILLER / PUMP / UPS / CRAC 等） */
    @TableField("device_type")
    private String deviceType;

    /** 位置 */
    private String location;

    /** 运行状态（RUNNING / STOPPED / FAULT 等） */
    private String status;

    /** 负载率（%） */
    @TableField("load_rate")
    private BigDecimal loadRate;

    @TableField("created_at")
    private LocalDateTime createdAt;

    @TableField("updated_at")
    private LocalDateTime updatedAt;
}
