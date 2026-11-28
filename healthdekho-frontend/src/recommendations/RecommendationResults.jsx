import DataTable from '../components/DataTable.jsx'
import RegisterPolicyLink from '../components/RegisterPolicyLink.jsx'
import { formatLabel, formatMoney, formatTerm } from '../utils/insuranceDisplay.js'

const columns = [
  { field: 'productCode', label: 'Product Code' },
  { field: 'rankOrder', label: 'Rank' },
  { field: 'policyName', label: 'Policy Name' },
  { field: 'policyType', label: 'Policy Type', format: type => <span className="data-table-category">{formatLabel(type)}</span> },
  { field: 'termMonths', label: 'Policy Term', format: formatTerm },
  { field: 'sumInsured', label: 'Sum Insured', format: formatMoney, number: true },
  { field: 'premiumFrequency', label: 'Premium Frequency', format: formatLabel },
  { field: 'premiumAmount', label: 'Premium Amount per Installment', format: formatMoney, number: true },
  {
    field: 'recommendationReason',
    label: 'Recommendation Reason',
    format: value => <span className="recommendation-explanation">{value}</span>,
  },
  {
    field: 'suitability',
    label: 'Suitability',
    format: value => <span className="recommendation-explanation">{value}</span>,
  },
  {
    field: 'productId',
    label: 'Action',
    format: (productId, { policyName }) => <RegisterPolicyLink productId={productId} policyName={policyName} />,
  },
]

export default function RecommendationResults({ labelledBy, recommendations }) {
  return recommendations.length
    ? (
      <div className="recommendation-results">
        <p className="recommendation-scroll-hint" id={`${labelledBy}-scroll-hint`}>
          Scroll horizontally on smaller screens to compare all fields.
        </p>
        <DataTable labelledBy={labelledBy} describedBy={`${labelledBy}-scroll-hint`}
          columns={columns} rows={recommendations} rowId="productId" stackOnMobile={false} />
      </div>
    )
    : <p className="recommendation-card-body recommendation-empty" role="status">No products were recommended for this request.</p>
}
