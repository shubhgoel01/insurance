import DataTable from '../components/DataTable.jsx'
import RegisterPolicyLink from '../components/RegisterPolicyLink.jsx'
import { formatLabel, formatMoney, formatTerm } from '../utils/insuranceDisplay.js'

const columns = [
  { field: 'productCode', label: 'Product Code' },
  { field: 'policyName', label: 'Policy Name' },
  { field: 'policyType', label: 'Policy Type', format: type => <span className="data-table-category">{formatLabel(type)}</span> },
  { field: 'termMonths', label: 'Policy Term', format: formatTerm },
  { field: 'sumInsured', label: 'Sum Insured', format: formatMoney, number: true },
  { field: 'premiumFrequency', label: 'Premium Frequency', format: formatLabel },
  {
    field: 'premiumAmount',
    label: <>Premium Amount <span className="data-table-caption">per installment</span></>,
    format: formatMoney,
    number: true,
  },
  {
    field: 'productId',
    label: 'Action',
    format: (productId, { policyName }) => <RegisterPolicyLink productId={productId} policyName={policyName} />,
  },
]

export default function ProductsTable({ rows }) {
  return (
    <div className="products-table">
      <p className="products-scroll-hint" id="products-scroll-hint">
        Scroll horizontally on smaller screens to see all columns.
      </p>
      <DataTable labelledBy="products-table-heading" describedBy="products-scroll-hint"
        columns={columns} rows={rows} rowId="productId" stackOnMobile={false} />
    </div>
  )
}
