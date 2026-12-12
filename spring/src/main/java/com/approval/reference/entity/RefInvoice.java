package com.approval.reference.entity;

import com.approval.common.BaseEntity;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 历史发票参考数据（S21，V16 建表）。只读。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("approval_ref_invoice")
public class RefInvoice extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String invoiceNo;
    private Long vendorId;
    private BigDecimal amount;
    private String currency;
    private LocalDate invoiceDate;
    private String status;
    private String sourceSystem;
    private String sourceSnapshot;
    private String sourceRecordId;
    private String sourceChecksum;
    private Boolean isSynthetic;
}
