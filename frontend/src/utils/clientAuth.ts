import Cookies from "js-cookie";

/** Header Authorization của khách đang đăng nhập (backend kiểm tra đúng chủ đơn hàng). */
export const clientAuthHeader = (): Record<string, string> => {
  const token = Cookies.get("token-client");
  return token ? { Authorization: `Bearer ${token}` } : {};
};
