package com.shopflow.inventory.domain.port;

import com.shopflow.inventory.domain.StockMovement;

/** Sổ kho chỉ thêm: không có hàm sửa hay xóa (CLAUDE.md). */
public interface StockMovements {

    void append(StockMovement movement);
}
