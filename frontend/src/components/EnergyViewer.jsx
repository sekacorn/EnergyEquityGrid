import { downloadTable } from '../utils/tableDocument'
import { Component, memo, useState } from 'react'
import { Canvas } from '@react-three/fiber'
import { OrbitControls, Sphere, Box, Cone } from '@react-three/drei'
import { Vector3 } from 'three'

const EnergyPoint = memo(function EnergyPoint({ position, type, potential }) {
  const getColor = () => {
    if (type === 'solar') return '#facc15'
    if (type === 'wind') return '#2563eb'
    if (type === 'hydro') return '#06b6d4'
    return '#16a34a'
  }

  const getScale = () => Math.max(0.5, Math.min(3, potential / 500))

  return (
    <group position={position}>
      {type === 'solar' && (
        <Sphere args={[getScale(), 16, 16]}>
          <meshStandardMaterial color={getColor()} emissive={getColor()} emissiveIntensity={0.5} />
        </Sphere>
      )}
      {type === 'wind' && (
        <Cone args={[getScale(), getScale() * 2, 8]}>
          <meshStandardMaterial color={getColor()} emissive={getColor()} emissiveIntensity={0.5} />
        </Cone>
      )}
      {type !== 'solar' && type !== 'wind' && (
        <Box args={[getScale(), getScale(), getScale()]}>
          <meshStandardMaterial color={getColor()} />
        </Box>
      )}
    </group>
  )
})

function Grid() {
  return <gridHelper args={[100, 50, '#888888', '#444444']} />
}

// Keep the text equivalent and navigation available if WebGL fails.
class MapBoundary extends Component {
  state = { failed: false }

  static getDerivedStateFromError() {
    return { failed: true }
  }

  render() {
    if (this.state.failed) {
      return <p role="status">3D view unavailable. All locations and values are in the table below.</p>
    }
    return this.props.children
  }
}

const step = Math.PI / 12

function pan(view, horizontal, vertical) {
  const offset = new Vector3(horizontal, vertical, 0)
    .applyQuaternion(view.object.quaternion)
    .multiplyScalar(view.getDistance() / 10)
  view.target.add(offset)
  view.object.position.add(offset)
}

const actions = {
  'Rotate left': view => view.setAzimuthalAngle(view.getAzimuthalAngle() - step),
  'Rotate right': view => view.setAzimuthalAngle(view.getAzimuthalAngle() + step),
  'Tilt up': view => view.setPolarAngle(Math.max(0, view.getPolarAngle() - step)),
  'Tilt down': view => view.setPolarAngle(view.getPolarAngle() + step),
  'Pan left': view => pan(view, -1, 0),
  'Pan right': view => pan(view, 1, 0),
  'Pan up': view => pan(view, 0, 1),
  'Pan down': view => pan(view, 0, -1),
  'Zoom in': view => view.dollyIn(0.8),
  'Zoom out': view => view.dollyOut(0.8),
  'Reset view': view => view.reset()
}

function EnergyMap({ points }) {
  const [view, setView] = useState(null)
  const [description, setDescription] = useState('')

  function move(action) {
    if (!view) return
    action(view)
    view.update()
    const degrees = angle => Math.round(angle * 180 / Math.PI)
    const center = view.target.toArray().map(value => value.toFixed(1)).join(', ')
    setDescription(`Distance ${view.getDistance().toFixed(1)}. Rotation ${degrees(view.getAzimuthalAngle())} degrees. Elevation ${90 - degrees(view.getPolarAngle())} degrees. Center ${center}.`)
  }

  const convertToPosition = (lat, lon, index) => {
    const x = (lon / 180) * 50
    const y = index * 0.5
    const z = (lat / 90) * 50
    return [x, y, z]
  }

  return (
    <>
      <div
        className="w-full h-[50vh] min-h-[300px] bg-slate-900 rounded-lg overflow-hidden relative"
        role="img"
        aria-label="Renewable energy sites. Larger markers mean higher potential. Site values follow the controls."
      >
        <Canvas frameloop="demand" camera={{ position: [30, 30, 30], fov: 60 }}>
          <ambientLight intensity={0.5} />
          <pointLight position={[50, 50, 50]} intensity={1} />
          <pointLight position={[-50, -50, -50]} intensity={0.5} />

          <Grid />

          {points.map((point, index) => (
            <EnergyPoint
              key={point.id || index}
              position={convertToPosition(point.latitude, point.longitude, index)}
              type={point.energyType}
              potential={point.potential}
            />
          ))}

          <OrbitControls ref={setView} enableDamping={false} minDistance={1} maxDistance={300} maxPolarAngle={Math.PI / 2} />
        </Canvas>
      </div>
      <p className="text-sm text-slate-700">
        Yellow spheres show solar sites and blue cones show wind sites. Use the buttons, or drag to rotate,
        right-drag to pan and scroll to zoom.
      </p>
      <div role="group" aria-label="Map controls" className="flex flex-wrap gap-3">
        {Object.entries(actions).map(([name, action]) => (
          <button
            type="button" key={name} disabled={!view} onClick={() => move(action)}
            className="rounded bg-slate-800 text-white px-3 py-2 disabled:cursor-wait"
          >{name}</button>
        ))}
      </div>
      <p className="text-sm text-slate-700" role="status">{view ? description : 'Loading 3D view...'}</p>
    </>
  )
}

function EnergyViewer({ energyData = [] }) {
  const caption = energyData.length ? 'Renewable energy locations' : 'Sample renewable energy locations'
  const sampleData = energyData.length > 0
    ? energyData
    : [
        { id: 1, latitude: 40.7128, longitude: -74.006, energyType: 'solar', potential: 850, source: 'NREL' },
        { id: 2, latitude: 34.0522, longitude: -118.2437, energyType: 'solar', potential: 920, source: 'NREL' },
        { id: 3, latitude: 51.5074, longitude: -0.1278, energyType: 'wind', potential: 650, source: 'IRENA' },
        { id: 4, latitude: -33.8688, longitude: 151.2093, energyType: 'solar', potential: 880, source: 'NREL' },
        { id: 5, latitude: 35.6762, longitude: 139.6503, energyType: 'wind', potential: 720, source: 'IRENA' }
      ]

  return (
    <section aria-labelledby="energy-viewer-heading" className="space-y-4 relative">
      <h2 id="energy-viewer-heading" className="sr-only">Energy viewer</h2>
      <MapBoundary>
        <EnergyMap points={sampleData} />
      </MapBoundary>

      <div className="bg-white rounded-lg border border-slate-200 p-4">
        <h3 className="font-semibold text-slate-900 mb-2">Accessible Data Summary</h3>
        <p className="text-sm text-slate-700 mb-3">
          The table lists the sites in the viewer. Store downloaded location data privately.
        </p>
        <button type="button" className="mb-3 text-teal-900 underline" onClick={() =>
          downloadTable('energy-sites.html', caption,
            ['Site', 'Source', 'Type', 'Latitude (degrees)', 'Longitude (degrees)', 'Potential (kW)'],
            sampleData.map((point, index) => [
              'Site ' + (index + 1), point.source, point.energyType, point.latitude, point.longitude, point.potential
            ]))
        }>Download site table (HTML)</button>
        <div role="region" aria-label="Energy locations" tabIndex={0}
          className="relative overflow-x-auto focus-visible:outline focus-visible:outline-2 focus-visible:outline-teal-700">
          <table className="min-w-full text-sm [overflow-wrap:normal]">
            <caption className="sr-only">{caption} shown in the 3D viewer</caption>
            <thead>
              <tr className="text-left border-b border-slate-200">
                <th scope="col" className="py-2 pr-4">Site</th>
                <th scope="col" className="py-2 pr-4">Source</th>
                <th scope="col" className="py-2 pr-4">Type</th>
                <th scope="col" className="py-2 pr-4">Latitude</th>
                <th scope="col" className="py-2 pr-4">Longitude</th>
                <th scope="col" className="py-2 pr-4">Potential (kW)</th>
              </tr>
            </thead>
            <tbody>
              {sampleData.map((point, index) => (
                <tr key={point.id} className="border-b border-slate-100">
                  <th scope="row" className="py-2 pr-4 text-left">Site {index + 1}</th>
                  <td className="py-2 pr-4">{point.source}</td>
                  <td className="py-2 pr-4 capitalize">{point.energyType}</td>
                  <td className="py-2 pr-4">{point.latitude}</td>
                  <td className="py-2 pr-4">{point.longitude}</td>
                  <td className="py-2 pr-4">{point.potential}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>
    </section>
  )
}

export default EnergyViewer
