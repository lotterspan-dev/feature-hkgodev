-- Ảnh theo màu cho biến thể mẫu: /products/<nhóm>-<màu>.svg, nhóm theo danh mục của sản phẩm (shirts, pants, shoes),
-- màu theo thuộc tính color (đỏ, xanh, đen, trắng -> red, blue, black, white).
UPDATE variants v
JOIN products p ON p.id = v.product_id
SET v.image_url = CONCAT('/products/',
        ELT(CAST(CONV(RIGHT(p.category_id, 12), 16, 10) AS UNSIGNED), 'shirts', 'pants', 'shoes'), '-',
        CASE JSON_UNQUOTE(JSON_EXTRACT(v.attributes, '$.color'))
            WHEN 'đỏ' THEN 'red' WHEN 'xanh' THEN 'blue' WHEN 'đen' THEN 'black' WHEN 'trắng' THEN 'white' END, '.svg')
WHERE JSON_UNQUOTE(JSON_EXTRACT(v.attributes, '$.color')) IN ('đỏ', 'xanh', 'đen', 'trắng');
