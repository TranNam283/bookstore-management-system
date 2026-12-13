import LayoutPage from "../../components/admin/layout/LayoutPage";
import Promotion from "../../components/admin/promotion/Promotion";

function OrderPromotionPage() {
  return (
    <LayoutPage>
      <Promotion kind="order" />
    </LayoutPage>
  );
}

export default OrderPromotionPage;
