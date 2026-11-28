import './DataTable.css'

export default function DataTable({ id, ref, labelledBy, describedBy, columns, rows, rowId, stackOnMobile = true }) {
  return (
    <div id={id} ref={ref} className="data-table-scroll" role="region" aria-labelledby={labelledBy}
      aria-describedby={describedBy} tabIndex={0}>
      <table className={stackOnMobile ? 'data-table data-table--stacked' : 'data-table'} role="table" aria-labelledby={labelledBy}>
        <thead role="rowgroup">
          <tr role="row">
            {columns.map(({ field, label, number }) => (
              <th key={field} scope="col" role="columnheader" className={number ? 'data-table-number' : undefined}>
                {label}
              </th>
            ))}
          </tr>
        </thead>
        <tbody role="rowgroup">
          {rows.map(row => (
            <tr key={row[rowId]} role="row">
              {columns.map(({ field, label, format, number }, index) => {
                const Cell = index === 0 ? 'th' : 'td'
                return (
                  <Cell
                    key={field}
                    role={index === 0 ? 'rowheader' : 'cell'}
                    scope={index === 0 ? 'row' : undefined}
                    className={number ? 'data-table-number' : undefined}
                  >
                    <span className="data-table-label" aria-hidden="true">{label}</span>
                    <span className="data-table-value">{format ? format(row[field], row) : row[field]}</span>
                  </Cell>
                )
              })}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}
