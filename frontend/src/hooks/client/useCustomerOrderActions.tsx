import axios from "axios";
import { useState } from "react";
import toast from "react-hot-toast";
import { askReason } from "../../utils/askReason";
import { clientAuthHeader } from "../../utils/clientAuth";
import type { Order } from "../../types/type";

const API = import.meta.env.VITE_BACKEND_URL;

const CANCEL_REASONS = [
  "Muốn thay đổi địa chỉ giao hàng",
  "Muốn thay đổi sách trong đơn hàng",
  "Muốn đổi phương thức thanh toán",
  "Tìm thấy chỗ khác giá tốt hơn",
  "Đổi ý, không muốn mua nữa",
];

const RETURN_REASONS = [
  "Sách bị lỗi in, thiếu trang",
  "Sách bị móp, rách bìa khi vận chuyển",
  "Giao sai sách so với đơn đặt",
  "Giao thiếu sách",
];

/** Thao tác của khách trên đơn hàng: hủy đơn, thanh toán lại MoMo, yêu cầu trả hàng. */
export default function useCustomerOrderActions(userId: string | undefined, onDone: () => unknown) {
  const [isLoading, setIsLoading] = useState(false);

  const cancelOrder = async (order: Order) => {
    if (!userId) return;
    const reason = await askReason({
      title: `Hủy đơn hàng #${order.orderCode}?`,
      text:
        order.status === 0
          ? "Sau khi hủy, đơn sẽ không được giao. Bạn có thể đặt lại bất cứ lúc nào."
          : "Đơn chưa thanh toán sẽ được hủy.",
      reasons: CANCEL_REASONS,
      confirmText: "Hủy đơn hàng",
      danger: true,
    });
    if (!reason) return;
    setIsLoading(true);
    try {
      await axios.post(
        `${API}/api/order/user/${userId}/${order.orderCode}/cancel`,
        { reason },
        { headers: clientAuthHeader() },
      );
      toast.success("Đã hủy đơn hàng");
      await onDone();
    } catch (err: any) {
      toast.error(err?.response?.data?.message || "Không hủy được đơn hàng");
      await onDone();
    } finally {
      setIsLoading(false);
    }
  };

  const requestReturn = async (order: Order) => {
    if (!userId) return;
    const reason = await askReason({
      title: `Yêu cầu trả hàng đơn #${order.orderCode}`,
      text: "Cửa hàng sẽ liên hệ lấy lại sách và hoàn tiền sau khi kiểm tra.",
      reasons: RETURN_REASONS,
      confirmText: "Gửi yêu cầu",
    });
    if (!reason) return;
    setIsLoading(true);
    try {
      await axios.post(
        `${API}/api/order/user/${userId}/${order.orderCode}/return`,
        { reason },
        { headers: clientAuthHeader() },
      );
      toast.success("Đã gửi yêu cầu trả hàng, vui lòng chờ cửa hàng duyệt");
      await onDone();
    } catch (err: any) {
      toast.error(err?.response?.data?.message || "Không gửi được yêu cầu trả hàng");
    } finally {
      setIsLoading(false);
    }
  };

  // Thanh toán lại đơn MoMo đang chờ thanh toán: tạo yêu cầu thanh toán mới rồi chuyển sang MoMo
  const payAgain = async (order: Order) => {
    setIsLoading(true);
    try {
      const res = await axios.post(`${API}/api/payment/momo/qr/${order.orderCode}`);
      window.location.href = res.data.payUrl;
    } catch (err: any) {
      toast.error(err?.response?.data?.message || "Không mở được trang thanh toán MoMo");
      await onDone();
      setIsLoading(false);
    }
  };

  return { cancelOrder, requestReturn, payAgain, isLoading };
}
