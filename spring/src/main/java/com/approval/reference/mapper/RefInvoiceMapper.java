package com.approval.reference.mapper;

import com.approval.reference.entity.RefInvoice;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface RefInvoiceMapper extends BaseMapper<RefInvoice> {

    @Select("""
            select * from approval_ref_invoice
             where vendor_id = #{vendorId}
               and invoice_no = #{invoiceNo}
               and is_deleted = false
            """)
    List<RefInvoice> findByVendorAndNo(@Param("vendorId") Long vendorId,
                                       @Param("invoiceNo") String invoiceNo);

    @Select("""
            select * from approval_ref_invoice
             where vendor_id = #{vendorId}
               and is_deleted = false
             order by invoice_date desc
             limit #{limit}
            """)
    List<RefInvoice> listByVendor(@Param("vendorId") Long vendorId, @Param("limit") int limit);
}
