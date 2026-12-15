import { Link, useLocation, useNavigate } from "react-router-dom";
import Image from "../Image";
import { useEffect } from "react";

type ResultView = { image: string; width: string; title: string; lines: string[] };

// Kết quả đặt hàng / thanh toán (backend chuyển khách về đây sau khi MoMo báo kết quả)
const RESULTS: Record<string, ResultView> = {
  successful: {
    image: "/assets/successful.png",
    width: "w-[100px]",
    title: "Đặt hàng thành công",
    lines: [
      "Cảm ơn Quý khách đã mua hàng tại shop của chúng tôi",
      "Đơn hàng đang chờ cửa hàng xác nhận. Bạn có thể theo dõi trạng thái đơn trong mục Đơn hàng.",
    ],
  },
  "payment-failed": {
    image: "/assets/fail.png",
    width: "w-[120px]",
    title: "Thanh toán chưa thành công",
    lines: [
      "Giao dịch MoMo đã bị hủy hoặc không thành công, bạn chưa bị trừ tiền.",
      "Đơn hàng vẫn được giữ trong thời hạn thanh toán: bạn có thể thanh toán lại hoặc hủy đơn trong chi tiết đơn hàng.",
    ],
  },
  fail: {
    image: "/assets/fail.png",
    width: "w-[120px]",
    title: "Đặt hàng thất bại",
    lines: [
      "Rất tiếc, chúng tôi không thể xử lý đơn hàng của bạn",
      "Một hoặc nhiều sản phẩm trong đơn hàng đã hết hàng. Số tiền bạn đã thanh toán đã được hoàn lại.",
    ],
  },
  "late-refunded": {
    image: "/assets/fail.png",
    width: "w-[120px]",
    title: "Đơn hàng đã bị hủy trước khi thanh toán",
    lines: [
      "Giao dịch đến sau khi đơn đã hết hạn thanh toán / đã hủy.",
      "Số tiền bạn vừa thanh toán đã được hoàn lại về ví MoMo. Vui lòng đặt lại đơn hàng.",
    ],
  },
  invalid: {
    image: "/assets/fail.png",
    width: "w-[120px]",
    title: "Kết quả thanh toán không hợp lệ",
    lines: ["Không xác minh được kết quả thanh toán (sai chữ ký). Đơn hàng không bị thay đổi."],
  },
};

function OrderResult() {
  const location = useLocation();
  const navigate = useNavigate();
  const searchParams = new URLSearchParams(location.search);

  const result = searchParams.get("result");
  const orderCode = searchParams.get("orderCode");
  const view = result ? RESULTS[result] : undefined;

  useEffect(() => {
    if (!view) {
      navigate("/", { replace: true });
    }
  }, [view, navigate]);

  if (!view) return null;
  return (
    <section className="my-[40px] px-[15px]">
      <div className="mx-auto max-w-[1200px] w-full">
        <div className="flex justify-center items-center min-h-[40vh] text-center">
          <div className="flex flex-col justify-center items-center gap-[15px]">
            <Image source={view.image} alt={""} className={view.width} loading="eager" />
            <h4 className="uppercase text-center">{view.title}</h4>
            {view.lines.map((line) => (
              <p key={line} className="font-medium">
                {line}
              </p>
            ))}
            <div className="flex flex-wrap justify-center gap-[10px]">
              {orderCode && (
                <Link
                  to={`/order/${orderCode}`}
                  className="text-white text-[0.9rem] font-medium px-[14px] py-[7px] bg-[#C62028]"
                >
                  Xem đơn hàng {orderCode}
                </Link>
              )}
              <Link to="/" className="text-[0.9rem] font-medium px-[14px] py-[7px] border border-gray-400">
                Tiếp tục mua sắm
              </Link>
            </div>
          </div>
        </div>
      </div>
    </section>
  );
}

export default OrderResult;
