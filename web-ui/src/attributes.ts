import type { TFunction } from 'i18next'

/**
 * Giá trị thuộc tính biến thể là dữ liệu do quản trị nhập (thường bằng tiếng Việt). Với màu, ánh xạ tên màu
 * (vi hoặc en) về một mã chuẩn để hiển thị theo ngôn ngữ đang chọn và vẽ chấm màu; tên lạ giữ nguyên.
 */
const COLOR_CODE: Record<string, string> = {
  'đỏ': 'red', red: 'red', 'xanh': 'blue', 'xanh dương': 'blue', blue: 'blue', 'đen': 'black', black: 'black',
  'trắng': 'white', white: 'white', 'nâu': 'brown', brown: 'brown', be: 'beige', beige: 'beige',
  'xám': 'gray', gray: 'gray', grey: 'gray', 'hồng': 'pink', pink: 'pink', 'vàng': 'yellow', yellow: 'yellow',
  'xanh lá': 'green', green: 'green',
}

export const COLOR_HEX: Record<string, string> = {
  red: '#b91c1c', blue: '#1e40af', black: '#1c1917', white: '#f5f5f4', brown: '#92400e', beige: '#d6c3a1',
  gray: '#78716c', pink: '#f9a8d4', yellow: '#eab308', green: '#166534',
}

export const colorCode = (value: string): string | undefined => COLOR_CODE[value.trim().toLowerCase()]

/** Nhãn hiển thị của một giá trị thuộc tính theo ngôn ngữ hiện tại. */
export function attributeValueLabel(t: TFunction, key: string, value: string): string {
  const code = key === 'color' ? colorCode(value) : undefined
  return code ? t(`color.${code}`, { defaultValue: value }) : value
}
