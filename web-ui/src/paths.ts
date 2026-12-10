/** Chỉ cho quay về đường dẫn nội bộ sau đăng nhập (tránh open redirect qua ?next=). */
export function safeNext(next: string | null): string {
  return next && next.startsWith('/') && !next.startsWith('//') ? next : '/products'
}
