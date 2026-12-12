-- 历史单据号统一为 SO 前缀（新单据已使用 SO）
update order_header
   set order_no = 'SO' || substr(order_no, 3)
 where order_no like 'AP%';
